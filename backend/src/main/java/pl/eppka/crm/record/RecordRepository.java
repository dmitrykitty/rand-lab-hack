package pl.eppka.crm.record;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pl.eppka.crm.record.AccessScope.SqlCondition;

/**
 * Generic SQL for all record types. Table and column names come only from {@link RecordType} metadata, never from the
 * request, so building the statements from strings is safe; all values go through bind parameters.
 */
@Repository
public class RecordRepository {

    private final JdbcClient jdbc;

    public RecordRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Records of one type visible in the scope, ordered by id, optionally narrowed to one id and/or one client. */
    public List<RecordView> find(RecordType type, AccessScope scope, Integer id, Integer clientId) {
        String columns = type.fields().stream().map(FieldSpec::column).collect(Collectors.joining(", "));
        String clientIdColumn = type.belongsToClient() ? "klient_id" : "NULL::integer AS klient_id";
        SqlCondition visible = scope.restrict(type.clientColumn());

        StringBuilder sql = new StringBuilder("SELECT id, " + clientIdColumn + ", " + columns
                + " FROM " + type.table() + " WHERE TRUE" + visible.sql());
        List<Object> params = new ArrayList<>(visible.params());
        if (id != null) {
            sql.append(" AND id = ?");
            params.add(id);
        }
        if (clientId != null && type.belongsToClient()) {
            sql.append(" AND klient_id = ?");
            params.add(clientId);
        }
        sql.append(" ORDER BY id");
        return jdbc.sql(sql.toString()).params(params).query((rs, row) -> toView(type, rs)).list();
    }

    public int insert(RecordType type, Map<String, Object> columns) {
        String names = String.join(", ", columns.keySet());
        String placeholders = columns.keySet().stream().map(column -> "?").collect(Collectors.joining(", "));
        return jdbc.sql("INSERT INTO " + type.table() + " (" + names + ") VALUES (" + placeholders + ") RETURNING id")
                .params(new ArrayList<>(columns.values()))
                .query(Integer.class).single();
    }

    /** Updates a visible record; returns false when it does not exist or is outside the scope. */
    public boolean update(RecordType type, int id, Map<String, Object> columns, AccessScope scope) {
        SqlCondition visible = scope.restrict(type.clientColumn());
        String assignments = columns.keySet().stream().map(column -> column + " = ?").collect(Collectors.joining(", "));
        List<Object> params = new ArrayList<>(columns.values());
        params.add(id);
        params.addAll(visible.params());
        return jdbc.sql("UPDATE " + type.table() + " SET " + assignments + " WHERE id = ?" + visible.sql())
                .params(params).update() > 0;
    }

    /** Deletes a visible record; returns false when nothing was deleted. */
    public boolean delete(RecordType type, int id, AccessScope scope) {
        SqlCondition visible = scope.restrict(type.clientColumn());
        List<Object> params = new ArrayList<>(List.of(id));
        params.addAll(visible.params());
        return jdbc.sql("DELETE FROM " + type.table() + " WHERE id = ?" + visible.sql()).params(params).update() > 0;
    }

    public boolean isClientVisible(int clientId, AccessScope scope) {
        SqlCondition visible = scope.restrict("id");
        List<Object> params = new ArrayList<>(List.of(clientId));
        params.addAll(visible.params());
        return jdbc.sql("SELECT 1 FROM klienci WHERE id = ?" + visible.sql())
                .params(params).query(Integer.class).optional().isPresent();
    }

    /** Locks a visible client row for the rest of the transaction (before deleting it). */
    public boolean lockVisibleClient(int clientId, AccessScope scope) {
        SqlCondition visible = scope.restrict("id");
        List<Object> params = new ArrayList<>(List.of(clientId));
        params.addAll(visible.params());
        return jdbc.sql("SELECT id FROM klienci WHERE id = ?" + visible.sql() + " FOR UPDATE")
                .params(params).query(Integer.class).optional().isPresent();
    }

    public void assignScope(int clientId, String scope) {
        jdbc.sql("INSERT INTO zakresy (klient_id, zakres) VALUES (?, ?)").params(clientId, scope).update();
    }

    public void removeScopeAssignment(int clientId) {
        jdbc.sql("DELETE FROM zakresy WHERE klient_id = ?").param(clientId).update();
    }

    private static RecordView toView(RecordType type, ResultSet rs) throws SQLException {
        Map<String, String> fields = new LinkedHashMap<>();
        for (FieldSpec field : type.fields()) {
            fields.put(field.name(), asText(rs.getObject(field.column())));
        }
        Integer clientId = rs.getObject("klient_id", Integer.class);
        return new RecordView(rs.getInt("id"), clientId, fields);
    }

    /** Values are sent as text: NULL -> "", dates as YYYY-MM-DD, amounts with their scale ("12.50"). */
    private static String asText(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        return value.toString();
    }
}
