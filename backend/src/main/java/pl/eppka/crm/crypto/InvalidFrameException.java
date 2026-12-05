package pl.eppka.crm.crypto;

/** The request body is not a frame encrypted with the USB key (wrong JSON shape, Base64, length or GCM tag). */
public class InvalidFrameException extends Exception {

    public InvalidFrameException(String message) {
        super(message);
    }

    public InvalidFrameException(String message, Throwable cause) {
        super(message, cause);
    }
}
