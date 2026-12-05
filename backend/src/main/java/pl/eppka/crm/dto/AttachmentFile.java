package pl.eppka.crm.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/** Downloaded file: name and Base64 content. */
public record AttachmentFile(@JsonProperty("nazwa") String fileName, @JsonProperty("tresc") String content) {
}
