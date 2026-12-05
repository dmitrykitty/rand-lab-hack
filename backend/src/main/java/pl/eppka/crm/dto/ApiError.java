package pl.eppka.crm.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Failed /api answer: {"kod": 4xx/5xx, "blad": "message shown in the UI"}. */
public record ApiError(@JsonProperty("kod") int code, @JsonProperty("blad") String message) {
}
