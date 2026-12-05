package pl.eppka.crm.record;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.Map;

/**
 * A record as the frontend expects it: {@code {"id": 1, "klientId": 5 | null, "dane": {"field": "text", ...}}}.
 * All field values are strings; NULL becomes "".
 */
@JsonPropertyOrder({"id", "klientId", "dane"})
public record RecordView(
        @JsonProperty("id") int id,
        @JsonProperty("klientId") Integer clientId,
        @JsonProperty("dane") Map<String, String> fields) {
}
