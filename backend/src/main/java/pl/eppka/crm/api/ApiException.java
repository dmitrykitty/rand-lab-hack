package pl.eppka.crm.api;

/**
 * A business error returned to the frontend inside an encrypted frame as {@code {"kod": code, "blad": message}}.
 * Messages are shown in the UI, so they stay in Polish exactly as the legacy API phrased them.
 */
public class ApiException extends RuntimeException {

    private final int code;

    public ApiException(int code, String message) {
        super(message);
        this.code = code;
    }

    public int code() {
        return code;
    }

    public static ApiException badRequest(String message) {
        return new ApiException(400, message);
    }

    public static ApiException unauthorized(String message) {
        return new ApiException(401, message);
    }

    public static ApiException forbidden() {
        return new ApiException(403, "Twoje konto nie ma uprawnień do tej operacji.");
    }

    public static ApiException notFound() {
        return new ApiException(404, "Pozycja już nie istnieje.");
    }

    public static ApiException unknownType() {
        return new ApiException(404, "Nieznany typ.");
    }
}
