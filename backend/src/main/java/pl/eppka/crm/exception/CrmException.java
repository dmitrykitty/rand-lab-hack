package pl.eppka.crm.exception;

import lombok.Getter;
import org.springframework.http.HttpStatus;

/** Base exception of the application; every business error extends it and is handled by GlobalExceptionHandler. */
@Getter
public class CrmException extends RuntimeException {

    private final HttpStatus status;

    public CrmException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }
}
