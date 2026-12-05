package pl.eppka.crm.attachment;

import pl.eppka.crm.account.Account;
import pl.eppka.crm.api.ApiOperation;
import pl.eppka.crm.api.ApiOperations;
import pl.eppka.crm.api.RequestPayload;
import pl.eppka.crm.record.CreatedId;

/** /api operations for client files. Request fields: {@code klientId}, {@code id}, {@code nazwa}, {@code tresc}. */
@ApiOperations
class AttachmentOperations {

    private final AttachmentService attachments;

    AttachmentOperations(AttachmentService attachments) {
        this.attachments = attachments;
    }

    @ApiOperation("zalacznikDodaj")
    CreatedId upload(Account caller, RequestPayload payload) {
        return attachments.upload(caller.accessScope(), payload.integer("klientId"), payload.text("nazwa"),
                payload.text("tresc"));
    }

    @ApiOperation("zalacznikPobierz")
    AttachmentContent download(Account caller, RequestPayload payload) {
        return attachments.download(caller.accessScope(), payload.integer("klientId"), payload.integer("id"));
    }
}
