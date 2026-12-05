package pl.eppka.crm.common;

import org.springframework.http.HttpStatus;

public class ForbiddenException extends CrmException {

    public ForbiddenException() {
        this("Twoje konto nie ma uprawnień do tej operacji.");
    }

    public ForbiddenException(String message) {
        super(HttpStatus.FORBIDDEN, message);
    }
}
