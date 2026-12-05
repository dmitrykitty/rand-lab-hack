package pl.eppka.crm.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Objects;

/** Decrypted /api request. The frontend sends the operation in "op" and only the fields that operation needs. */
public record ApiRequest(
        @JsonProperty("op") String operation,
        @JsonProperty("typ") String type,
        Integer id,
        @JsonProperty("klientId") Integer clientId,
        @JsonProperty("dane") JsonNode data,
        String login,
        @JsonProperty("haslo") String password,
        @JsonProperty("nazwa") String name,
        @JsonProperty("rola") String role,
        @JsonProperty("zakres") String scope,
        @JsonProperty("tresc") String content) {

    public ApiRequest {
        operation = Objects.requireNonNullElse(operation, "");
        type = Objects.requireNonNullElse(type, "");
        login = Objects.requireNonNullElse(login, "").strip();
        password = Objects.requireNonNullElse(password, "");
        name = Objects.requireNonNullElse(name, "").strip();
        role = Objects.requireNonNullElse(role, "");
        scope = Objects.requireNonNullElse(scope, "").strip();
        content = Objects.requireNonNullElse(content, "");
    }
}
