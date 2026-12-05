package pl.eppka.crm.attachment;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** Downloaded file: {@code {"nazwa": "file.pdf", "tresc": Base64}}. */
@JsonPropertyOrder({"nazwa", "tresc"})
public record AttachmentContent(@JsonProperty("nazwa") String fileName, @JsonProperty("tresc") String base64Content) {
}
