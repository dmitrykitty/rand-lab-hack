package pl.eppka.crm.rag;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.AuthService;
import pl.eppka.crm.client.ClientRepository;
import pl.eppka.crm.common.BadRequestException;
import pl.eppka.crm.common.CrmException;
import pl.eppka.crm.common.ForbiddenException;
import pl.eppka.crm.common.UnauthorizedException;

/** Regulation search page (/rag) for logged-in portal users. */
@Controller
@RequiredArgsConstructor
public class RagController {

    private static final String LOGIN_REQUIRED = "Zaloguj się w portalu klienta, aby wyszukiwać regulaminy.";

    private final AuthService authService;
    private final RagService ragService;
    private final ClientRepository clients;

    @GetMapping("/rag")
    public String page(HttpServletRequest request, Model model) {
        Account user = currentUser(request);
        model.addAttribute("clients", clients.findVisibleWithRegulations(user.getScope()));
        return "rag";
    }

    @PostMapping("/rag")
    public String ask(@RequestParam(name = "pytanie", defaultValue = "") String question,
                      @RequestParam(name = "klientId", required = false) Integer clientId,
                      @RequestHeader(name = "Sec-Fetch-Site", defaultValue = "same-origin") String fetchSite,
                      HttpServletRequest request, HttpServletResponse response, Model model) {
        Account user = currentUser(request);
        if (!fetchSite.equals("same-origin")) {
            throw new ForbiddenException("Niedozwolone źródło żądania.");
        }
        String text = question.strip();
        model.addAttribute("question", text);
        model.addAttribute("clientId", clientId);
        model.addAttribute("clients", clients.findVisibleWithRegulations(user.getScope()));
        if (text.isEmpty() || text.length() > 500 || text.contains("\0")) {
            throw new BadRequestException("Wpisz pytanie o długości do 500 znaków.");
        }
        RagAnswer result = ragService.ask(text, clientId, user);
        model.addAttribute("result", result);
        if (result.error() != null) {  // model unavailable: the found sources are still shown
            response.setStatus(503);
            model.addAttribute("error", result.error());
        }
        return "rag";
    }

    /** This page answers with HTML, so its errors are rendered here instead of the /api frame handler. */
    @ExceptionHandler(CrmException.class)
    public String error(CrmException e, HttpServletResponse response, Model model) {
        response.setStatus(e.getStatus().value());
        model.addAttribute("error", e.getMessage());
        return "rag";
    }

    private Account currentUser(HttpServletRequest request) {
        try {
            return authService.currentUser(request);
        } catch (UnauthorizedException e) {
            throw new UnauthorizedException(LOGIN_REQUIRED);
        }
    }
}
