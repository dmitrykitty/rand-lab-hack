package pl.eppka.crm.exception;

import org.springframework.http.HttpStatus;

public class UnauthorizedException extends CrmException {

    public UnauthorizedException(String message) {
        super(HttpStatus.UNAUTHORIZED, message);
    }
}
