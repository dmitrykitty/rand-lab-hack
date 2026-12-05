package pl.eppka.crm.dto;

import static pl.eppka.crm.dto.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import pl.eppka.crm.repository.AttachmentRepository.AttachmentSummary;

/** Attachment metadata shown in the list ("dane" of an attachment record). */
public record AttachmentFields(
        @JsonProperty("nazwaPliku") String fileName,
        @JsonProperty("rozmiar") String size,
        @JsonProperty("sha256") String sha256) {

    public static AttachmentFields from(AttachmentSummary attachment) {
        return new AttachmentFields(text(attachment.getFileName()), text(attachment.getSize()), text(attachment.getSha256()));
    }
}
