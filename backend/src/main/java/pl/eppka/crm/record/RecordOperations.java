package pl.eppka.crm.record;

import java.util.List;
import java.util.function.Supplier;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.Role;
import pl.eppka.crm.api.ApiException;
import pl.eppka.crm.api.ApiOperation;
import pl.eppka.crm.api.ApiOperations;
import pl.eppka.crm.api.RequestPayload;

/**
 * /api operations on CRM records. Request fields: {@code typ} (record type), {@code id}, {@code klientId},
 * {@code dane} (field values for create/update).
 */
@ApiOperations
class RecordOperations {

    private final RecordService records;

    RecordOperations(RecordService records) {
        this.records = records;
    }

    @ApiOperation("lista")
    List<RecordView> list(Account caller, RequestPayload payload) {
        RecordType type = type(payload, true, ApiException::unknownType);
        return records.list(type, caller.accessScope(), payload.integer("klientId"));
    }

    @ApiOperation("jeden")
    RecordView get(Account caller, RequestPayload payload) {
        RecordType type = type(payload, false, ApiException::notFound);
        return records.get(type, caller.accessScope(), payload.integer("id"));
    }

    @ApiOperation("dodaj")
    CreatedId create(Account caller, RequestPayload payload) {
        RecordType type = type(payload, false, ApiException::unknownType);
        return records.create(type, caller.accessScope(), payload.node("dane"), payload.integer("klientId"));
    }

    @ApiOperation("zmien")
    CreatedId update(Account caller, RequestPayload payload) {
        RecordType type = type(payload, false, ApiException::unknownType);
        return records.update(type, caller.accessScope(), payload.integer("id"), payload.node("dane"),
                payload.integer("klientId"));
    }

    @ApiOperation(value = "usun", minimumRole = Role.MANAGER)
    Object delete(Account caller, RequestPayload payload) {
        RecordType type = type(payload, false, ApiException::unknownType);
        records.delete(type, caller.accessScope(), payload.integer("id"));
        return null;
    }

    /** Attachments can only be listed here; everything else about them has its own operations. */
    private static RecordType type(RequestPayload payload, boolean allowAttachments, Supplier<ApiException> unknown) {
        return RecordType.fromWireName(payload.text("typ"))
                .filter(type -> allowAttachments || type.isEditable())
                .orElseThrow(unknown);
    }
}
