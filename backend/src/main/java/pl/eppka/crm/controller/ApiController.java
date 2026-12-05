package pl.eppka.crm.controller;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import pl.eppka.crm.dto.ApiRequest;
import pl.eppka.crm.dto.ApiResponse;
import pl.eppka.crm.security.FrameCipher;
import pl.eppka.crm.service.ApiService;

/**
 * The single endpoint of the (unchanged) frontend: POST /api with an encrypted frame in and out.
 * The X-CRM header protects against CSRF: a cross-site form cannot send custom headers.
 * Errors are thrown as CrmException and handled by GlobalExceptionHandler.
 */
@RestController
@RequiredArgsConstructor
public class ApiController {

    private final FrameCipher frameCipher;
    private final ApiService apiService;

    @PostMapping(path = "/api", produces = MediaType.APPLICATION_JSON_VALUE)
    public String handle(@RequestHeader("X-CRM") String csrfHeader, @RequestBody(required = false) String body,
                         HttpServletRequest http) {
        ApiRequest request = frameCipher.decrypt(body, ApiRequest.class);
        return frameCipher.encrypt(ApiResponse.ok(apiService.execute(request, http)));
    }
}
