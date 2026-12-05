package pl.eppka.crm.common;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import pl.eppka.crm.api.ApiController;
import pl.eppka.crm.api.ApiError;
import pl.eppka.crm.api.FrameCipher;

/**
 * Turns exceptions into responses for the frontend. The frontend protocol always expects HTTP 200 with an encrypted
 * frame {"kod": status, "blad": message}; only broken transport (no X-CRM header, undecryptable body) is plain text.
 */
@Slf4j
@RestControllerAdvice(assignableTypes = ApiController.class)
@RequiredArgsConstructor
public class GlobalExceptionHandler {

    private final FrameCipher frames;

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ResponseEntity<String> handleMissingHeader(MissingRequestHeaderException e) {
        return ResponseEntity.status(403).contentType(MediaType.TEXT_PLAIN).body("Brak naglowka X-CRM");
    }

    @ExceptionHandler(CrmException.class)
    public ResponseEntity<String> handleCrmException(CrmException e) {
        return frame(new ApiError(e.getStatus().value(), e.getMessage()));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<String> handleDataIntegrity(DataIntegrityViolationException e) {
        return frame(new ApiError(400, "Pozycja ma powiązane dane albo wybrany klient już nie istnieje."));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<String> handleUnexpected(Exception e) {
        if (e instanceof ErrorResponse error) {
            // Spring MVC / transport errors (wrong HTTP method, body that is not a valid frame): plain HTTP status
            return ResponseEntity.status(error.getStatusCode()).contentType(MediaType.TEXT_PLAIN)
                    .body(error.getBody().getDetail());
        }
        log.error("Unexpected error", e);
        return frame(new ApiError(500, "Błąd serwera."));
    }

    private ResponseEntity<String> frame(ApiError error) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(frames.encrypt(error));
    }
}
