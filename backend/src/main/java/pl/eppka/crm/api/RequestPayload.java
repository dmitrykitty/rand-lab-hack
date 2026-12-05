package pl.eppka.crm.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * The decrypted request object. Accessors are deliberately forgiving, like the legacy API: a field of the wrong JSON
 * type reads as missing, and validation further down decides what that means.
 */
public final class RequestPayload {

    private final ObjectNode json;

    public RequestPayload(ObjectNode json) {
        this.json = json;
    }

    public String operation() {
        return text("op");
    }

    /** The field as a string, or "" when it is missing or not a JSON string. */
    public String text(String field) {
        JsonNode value = json.get(field);
        return value != null && value.isTextual() ? value.asText() : "";
    }

    /** The field as a 32-bit integer, or null when missing or not an integer literal (1.0, "1" and true are not). */
    public Integer integer(String field) {
        JsonNode value = json.get(field);
        return value != null && value.isInt() ? value.intValue() : null;
    }

    public JsonNode node(String field) {
        JsonNode value = json.get(field);
        return value != null ? value : MissingNode.getInstance();
    }
}
