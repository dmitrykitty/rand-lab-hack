package pl.eppka.crm.exception;

import org.springframework.http.HttpStatus;

public class NotFoundException extends CrmException {

    public NotFoundException() {
        this("Pozycja już nie istnieje.");
    }

    public NotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, message);
    }
}
