package pl.eppka.crm.attachment;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Downloaded file: name and Base64 content. */
public record AttachmentFile(@JsonProperty("nazwa") String fileName, @JsonProperty("tresc") String content) {
}
