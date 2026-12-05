package pl.eppka.crm.record;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Response of create/update operations: {@code {"id": 123}}. */
public record CreatedId(@JsonProperty("id") int id) {
}
