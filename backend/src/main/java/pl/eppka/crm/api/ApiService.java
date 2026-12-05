package pl.eppka.crm.api;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.NestedExceptionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.AccountRepository;
import pl.eppka.crm.account.AccountService;
import pl.eppka.crm.account.AccountView;
import pl.eppka.crm.api.OperationRegistry.RegisteredOperation;
import pl.eppka.crm.session.SessionCookies;
import pl.eppka.crm.session.SessionToken;
import pl.eppka.crm.session.SessionTokens;

/**
 * Executes one decrypted /api request: session handling, one database transaction per request, dispatch to the
 * operation handler and mapping of every outcome to {@link ApiResponse}. A failed request is rolled back as a whole
 * and never sets cookies.
 */
@Service
public class ApiService {

    private static final Logger log = LoggerFactory.getLogger(ApiService.class);
    private static final String FOREIGN_KEY_VIOLATION = "23503";

    private final OperationRegistry operations;
    private final AccountService accountService;
    private final AccountRepository accountRepository;
    private final SessionTokens sessionTokens;
    private final SessionCookies sessionCookies;
    private final TransactionTemplate transaction;

    public ApiService(OperationRegistry operations, AccountService accountService, AccountRepository accountRepository,
                      SessionTokens sessionTokens, SessionCookies sessionCookies, TransactionTemplate transaction) {
        this.operations = operations;
        this.accountService = accountService;
        this.accountRepository = accountRepository;
        this.sessionTokens = sessionTokens;
        this.sessionCookies = sessionCookies;
        this.transaction = transaction;
    }

    public Result handle(RequestPayload payload, Optional<String> sessionCookie, boolean secureCookie) {
        List<String> cookies = new ArrayList<>();
        try {
            Object data = transaction.execute(status -> execute(payload, sessionCookie, secureCookie, cookies));
            return new Result(ApiResponse.success(data), cookies);
        } catch (ApiException e) {
            return new Result(ApiResponse.failure(e.code(), e.getMessage()), List.of());
        } catch (RuntimeException e) {
            if (isForeignKeyViolation(e)) {
                return new Result(ApiResponse.failure(400,
                        "Pozycja ma powiązane dane albo wybrany klient już nie istnieje."), List.of());
            }
            // Only the type is logged: messages of database errors may contain customer data.
            log.error("Request '{}' failed: {}", payload.operation(), e.getClass().getName());
            log.debug("Request failure details", e);
            return new Result(ApiResponse.failure(500, "Błąd serwera."), List.of());
        }
    }

    private Object execute(RequestPayload payload, Optional<String> sessionCookie, boolean secure, List<String> cookies) {
        String name = payload.operation();
        if ("logowanie".equals(name)) {
            Account account = accountService.authenticate(Texts.strip(payload.text("login")), payload.text("haslo"));
            cookies.add(sessionCookies.issue(sessionTokens.issue(account), secure));
            return AccountView.of(account);
        }

        Optional<SessionToken> session = sessionCookie.flatMap(sessionTokens::read);
        Optional<RegisteredOperation> operation = operations.find(name);
        if (session.isPresent() && operation.map(op -> op.rules().locksAccounts()).orElse(false)) {
            accountRepository.lockTable();
        }
        Account caller = session.flatMap(accountService::resolveSession)
                .orElseThrow(() -> ApiException.unauthorized("Zaloguj się."));

        if ("wyloguj".equals(name)) {
            cookies.add(sessionCookies.clear(secure));
            return null;
        }
        Object result = operation.orElseThrow(() -> ApiException.badRequest("Nieznana operacja."))
                .invoke(caller, payload);
        if (sessionTokens.needsRefresh(session.get())) {
            cookies.add(sessionCookies.issue(sessionTokens.issue(caller), secure));
        }
        return result;
    }

    private static boolean isForeignKeyViolation(Throwable error) {
        return NestedExceptionUtils.getMostSpecificCause(error) instanceof SQLException sql
                && FOREIGN_KEY_VIOLATION.equals(sql.getSQLState());
    }

    /** Inner response plus the Set-Cookie headers to send with it. */
    public record Result(ApiResponse response, List<String> setCookieHeaders) {
    }
}
