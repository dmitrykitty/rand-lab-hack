package pl.eppka.crm.record;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import pl.eppka.crm.api.ApiException;

/**
 * CRUD on CRM records with access scopes. Every query is limited to clients visible in the caller's scope;
 * a record outside the scope behaves exactly as if it did not exist (404), so nothing leaks.
 */
@Service
public class RecordService {

    private final RecordRepository records;
    private final RecordValidator validator;

    public RecordService(RecordRepository records, RecordValidator validator) {
        this.records = records;
        this.validator = validator;
    }

    public List<RecordView> list(RecordType type, AccessScope scope, Integer clientId) {
        return records.find(type, scope, null, clientId);
    }

    public RecordView get(RecordType type, AccessScope scope, Integer id) {
        if (id == null) {
            throw ApiException.notFound();
        }
        return records.find(type, scope, id, null).stream().findFirst().orElseThrow(ApiException::notFound);
    }

    public CreatedId create(RecordType type, AccessScope scope, JsonNode data, Integer clientId) {
        Map<String, Object> columns = validatedColumns(type, scope, data, clientId);
        int id = records.insert(type, columns);
        if (type == RecordType.CLIENTS && !scope.isUnrestricted()) {
            // A client created by a scoped user must stay visible to that user.
            records.assignScope(id, scope.name());
        }
        return new CreatedId(id);
    }

    public CreatedId update(RecordType type, AccessScope scope, Integer id, JsonNode data, Integer clientId) {
        Map<String, Object> columns = validatedColumns(type, scope, data, clientId);
        if (id == null || !records.update(type, id, columns, scope)) {
            throw ApiException.notFound();
        }
        return new CreatedId(id);
    }

    public void delete(RecordType type, AccessScope scope, Integer id) {
        if (id == null) {
            throw ApiException.notFound();
        }
        if (type == RecordType.CLIENTS) {
            if (!records.lockVisibleClient(id, scope)) {
                throw ApiException.notFound();
            }
            // Fails with a foreign key violation (reported as 400) while the client still has related records.
            records.removeScopeAssignment(id);
            records.delete(type, id, AccessScope.of(null));
            return;
        }
        if (!records.delete(type, id, scope)) {
            throw ApiException.notFound();
        }
    }

    public boolean isClientVisible(Integer clientId, AccessScope scope) {
        return clientId != null && records.isClientVisible(clientId, scope);
    }

    private Map<String, Object> validatedColumns(RecordType type, AccessScope scope, JsonNode data, Integer clientId) {
        Map<String, Object> columns = validator.validate(type, data);
        if (type.belongsToClient()) {
            if (!isClientVisible(clientId, scope)) {
                throw ApiException.badRequest("Wybrany klient nie istnieje.");
            }
            columns.put("klient_id", clientId);
        }
        return columns;
    }
}
