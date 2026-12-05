package pl.eppka.crm.attachment;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import pl.eppka.crm.record.AccessScope;
import pl.eppka.crm.record.AccessScope.SqlCondition;

/** File contents live in PostgreSQL ({@code zalaczniki.tresc bytea}) together with name, size and SHA-256. */
@Repository
public class AttachmentRepository {

    private final JdbcClient jdbc;

    public AttachmentRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int insert(int clientId, String fileName, byte[] content, String sha256) {
        return jdbc.sql("""
                        INSERT INTO zalaczniki (klient_id, nazwa_pliku, rozmiar, sha256, tresc)
                        VALUES (?, ?, ?, ?, ?) RETURNING id""")
                .params(clientId, fileName, content.length, sha256, content)
                .query(Integer.class).single();
    }

    public Optional<StoredFile> find(int id, int clientId, AccessScope scope) {
        SqlCondition visible = scope.restrict("klient_id");
        List<Object> params = new ArrayList<>(List.of(id, clientId));
        params.addAll(visible.params());
        return jdbc.sql("SELECT nazwa_pliku, sha256, tresc FROM zalaczniki WHERE id = ? AND klient_id = ?" + visible.sql())
                .params(params)
                .query((rs, row) -> new StoredFile(rs.getString("nazwa_pliku"), rs.getString("sha256"),
                        rs.getBytes("tresc")))
                .optional();
    }

    public record StoredFile(String fileName, String sha256, byte[] content) {
    }
}
