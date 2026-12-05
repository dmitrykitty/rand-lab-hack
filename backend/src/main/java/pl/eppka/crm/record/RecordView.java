package pl.eppka.crm.record;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A record in the frontend format: {"id": 1, "klientId": 5 or null, "dane": {...}}. */
public record RecordView(int id, @JsonProperty("klientId") Integer clientId, @JsonProperty("dane") Object fields) {
}
