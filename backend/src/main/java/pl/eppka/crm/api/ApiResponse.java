package pl.eppka.crm.api;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** Inner (decrypted) response body. Transport is always HTTP 200; the business status travels in {@code kod}. */
public sealed interface ApiResponse {

    static ApiResponse success(Object data) {
        return new Success(200, data);
    }

    static ApiResponse failure(int code, String message) {
        return new Failure(code, message);
    }

    /** {@code {"kod": 200, "dane": ...}} — {@code dane} is present even when null. */
    @JsonPropertyOrder({"kod", "dane"})
    record Success(@JsonProperty("kod") int code, @JsonProperty("dane") Object data) implements ApiResponse {
    }

    /** {@code {"kod": 4xx/5xx, "blad": "message"}}. */
    @JsonPropertyOrder({"kod", "blad"})
    record Failure(@JsonProperty("kod") int code, @JsonProperty("blad") String message) implements ApiResponse {
    }
}
