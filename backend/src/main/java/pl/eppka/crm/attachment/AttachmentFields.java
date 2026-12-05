package pl.eppka.crm.attachment;

import static pl.eppka.crm.record.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import pl.eppka.crm.attachment.AttachmentRepository.AttachmentSummary;

/** Attachment metadata shown in the list ("dane" of an attachment record). */
public record AttachmentFields(
        @JsonProperty("nazwaPliku") String fileName,
        @JsonProperty("rozmiar") String size,
        @JsonProperty("sha256") String sha256) {

    public static AttachmentFields from(AttachmentSummary attachment) {
        return new AttachmentFields(text(attachment.getFileName()), text(attachment.getSize()), text(attachment.getSha256()));
    }
}
