package pl.eppka.crm.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import pl.eppka.crm.entity.Account;
import pl.eppka.crm.exception.BadRequestException;
import pl.eppka.crm.exception.CrmException;
import pl.eppka.crm.exception.ForbiddenException;
import pl.eppka.crm.exception.UnauthorizedException;
import pl.eppka.crm.repository.ClientRepository.RegulationFragment;
import pl.eppka.crm.service.AuthService;
import pl.eppka.crm.service.RagService;

/** Regulation search page (/rag) for logged-in portal users. */
@Controller
@RequiredArgsConstructor
public class RagController {

    private static final String LOGIN_REQUIRED = "Zaloguj się w portalu klienta, aby wyszukiwać regulaminy.";

    private final AuthService authService;
    private final RagService ragService;

    @GetMapping("/rag")
    public String page(HttpServletRequest request) {
        currentUser(request);
        return "rag";
    }

    @PostMapping("/rag")
    public String ask(@RequestParam(name = "pytanie", defaultValue = "") String question,
                      @RequestHeader(name = "Sec-Fetch-Site", defaultValue = "same-origin") String fetchSite,
                      HttpServletRequest request, HttpServletResponse response, Model model) {
        Account user = currentUser(request);
        if (!fetchSite.equals("same-origin")) {
            throw new ForbiddenException("Niedozwolone źródło żądania.");
        }
        String text = question.strip();
        if (text.isEmpty() || text.length() > 500 || text.contains("\0")) {
            throw new BadRequestException("Wpisz pytanie o długości do 500 znaków.");
        }
        List<RegulationFragment> fragments = ragService.search(text, user);
        model.addAttribute("question", text);
        model.addAttribute("fragments", fragments);
        try {
            model.addAttribute("answer", ragService.answer(text, fragments));
        } catch (CrmException e) {  // model unavailable: still show the fragments that were found
            response.setStatus(e.getStatus().value());
            model.addAttribute("error", e.getMessage());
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
