package pl.eppka.crm.rag;

import jakarta.servlet.http.HttpServletRequest;
import java.net.URLDecoder;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.AccountService;
import pl.eppka.crm.api.ApiException;
import pl.eppka.crm.api.Texts;
import pl.eppka.crm.session.SessionCookies;
import pl.eppka.crm.session.SessionToken;
import pl.eppka.crm.session.SessionTokens;
import pl.eppka.crm.web.PlainText;
import pl.eppka.crm.web.RequestBodies;

/**
 * Regulation search page {@code /rag}: a logged-in user asks a question, gets an answer from the language model
 * and the numbered source fragments. Uses the portal session cookie; only regulations of visible clients are searched.
 */
@RestController
class RagController {

    private static final Logger log = LoggerFactory.getLogger(RagController.class);
    private static final int MAX_FORM_BYTES = 16 * 1024;
    private static final int MAX_QUESTION_LENGTH = 500;
    private static final String LOGIN_REQUIRED = "Zaloguj się w portalu klienta, aby wyszukiwać regulaminy.";

    private final SessionCookies sessionCookies;
    private final SessionTokens sessionTokens;
    private final AccountService accounts;
    private final RegulationRetriever retriever;
    private final AnswerGenerator answerGenerator;

    RagController(SessionCookies sessionCookies, SessionTokens sessionTokens, AccountService accounts,
                  RegulationRetriever retriever, AnswerGenerator answerGenerator) {
        this.sessionCookies = sessionCookies;
        this.sessionTokens = sessionTokens;
        this.accounts = accounts;
        this.retriever = retriever;
        this.answerGenerator = answerGenerator;
    }

    @RequestMapping("/rag")
    ResponseEntity<byte[]> rag(HttpServletRequest request) {
        String method = request.getMethod();
        if (!"GET".equals(method) && !"POST".equals(method)) {
            return PlainText.notFound();
        }
        String question = "";
        List<RegulationFragment> fragments = List.of();
        try {
            SessionToken session = sessionCookies.read(request).flatMap(sessionTokens::read)
                    .orElseThrow(() -> ApiException.unauthorized(LOGIN_REQUIRED));
            if ("POST".equals(method)) {
                String fetchSite = request.getHeader("Sec-Fetch-Site");
                if (fetchSite != null && !"same-origin".equals(fetchSite)) {
                    throw new ApiException(403, "Niedozwolone źródło żądania.");
                }
                question = Texts.strip(formField(RequestBodies.read(request, MAX_FORM_BYTES), "pytanie"));
                int length = Texts.length(question);
                if (length < 1 || length > MAX_QUESTION_LENGTH || Texts.containsNul(question)) {
                    throw ApiException.badRequest("Wpisz pytanie o długości do 500 znaków.");
                }
            }
            Account account = accounts.resolveSession(session)
                    .orElseThrow(() -> ApiException.unauthorized(LOGIN_REQUIRED));
            String answer = "";
            if (!question.isEmpty()) {
                fragments = retriever.retrieve(question, account.accessScope());
                answer = answerGenerator.answer(question, fragments);
            }
            return page(200, RagPage.render(question, answer, fragments, ""));
        } catch (ApiException e) {
            return page(e.code(), RagPage.render(question, "", fragments, e.getMessage()));
        } catch (MalformedFormException e) {
            return page(400, RagPage.render("", "", List.of(), "Nieprawidłowe pytanie."));
        } catch (RuntimeException | java.io.IOException e) {
            log.error("RAG request failed: {}", e.getClass().getName());
            log.debug("RAG failure details", e);
            return page(500, RagPage.render("", "", List.of(), "Błąd serwera."));
        }
    }

    /** First non-empty value of an application/x-www-form-urlencoded field ("" when absent). */
    private static String formField(byte[] body, String name) throws MalformedFormException {
        String form;
        try {
            form = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(body)).toString();
        } catch (CharacterCodingException e) {
            throw new MalformedFormException();
        }
        for (String pair : form.split("&")) {
            int equals = pair.indexOf('=');
            if (equals < 0) {
                continue;
            }
            try {
                String key = URLDecoder.decode(pair.substring(0, equals), StandardCharsets.UTF_8);
                String value = URLDecoder.decode(pair.substring(equals + 1), StandardCharsets.UTF_8);
                if (key.equals(name) && !value.isEmpty()) {
                    return value;
                }
            } catch (IllegalArgumentException e) {
                throw new MalformedFormException();
            }
        }
        return "";
    }

    private static ResponseEntity<byte[]> page(int status, String html) {
        return ResponseEntity.status(status).contentType(PlainText.HTML_UTF8).cacheControl(CacheControl.noStore())
                .body(html.getBytes(StandardCharsets.UTF_8));
    }

    private static final class MalformedFormException extends Exception {
    }
}
