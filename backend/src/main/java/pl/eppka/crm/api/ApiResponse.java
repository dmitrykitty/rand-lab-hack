package pl.eppka.crm.api;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Successful /api answer: {"kod": 200, "dane": ...}. */
public record ApiResponse(@JsonProperty("kod") int code, @JsonProperty("dane") Object data) {

    public static ApiResponse ok(Object data) {
        return new ApiResponse(200, data);
    }
}
