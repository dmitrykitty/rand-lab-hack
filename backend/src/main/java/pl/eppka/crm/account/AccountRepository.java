package pl.eppka.crm.account;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/** SQL access to {@code konta}. */
@Repository
public class AccountRepository {

    private static final RowMapper<Account> ACCOUNT = (rs, row) -> new Account(
            rs.getString("login"), rs.getString("nazwa"), rs.getString("rola"),
            rs.getString("zakres"), rs.getString("skrot_hasla"));

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> findByLogin(String login) {
        // PostgreSQL rejects NUL in text parameters, and such a login cannot exist anyway.
        if (login == null || login.isEmpty() || login.indexOf('\0') >= 0) {
            return Optional.empty();
        }
        return jdbc.sql("SELECT login, nazwa, rola, zakres, skrot_hasla FROM konta WHERE login = ?")
                .param(login).query(ACCOUNT).optional();
    }

    /** Accounts sorted by login (byte order); a non-null scope limits the list to that scope. */
    public List<AccountView> findAll(String scope) {
        StringBuilder sql = new StringBuilder("SELECT login, nazwa, rola, zakres FROM konta");
        List<Object> params = new ArrayList<>();
        if (scope != null) {
            sql.append(" WHERE zakres = ?");
            params.add(scope);
        }
        sql.append(" ORDER BY login COLLATE \"C\"");
        return jdbc.sql(sql.toString()).params(params).query((rs, row) -> new AccountView(
                rs.getString("login"), rs.getString("nazwa"), rs.getString("rola"), rs.getString("zakres"))).list();
    }

    public void insert(Account account) {
        jdbc.sql("INSERT INTO konta (login, nazwa, rola, zakres, skrot_hasla) VALUES (?, ?, ?, ?, ?)")
                .params(account.login(), account.displayName(), account.roleName(), account.scope(),
                        account.passwordHash())
                .update();
    }

    public void update(String login, String displayName, String roleName, String passwordHash) {
        jdbc.sql("UPDATE konta SET nazwa = ?, rola = ?, skrot_hasla = ? WHERE login = ?")
                .params(displayName, roleName, passwordHash, login).update();
    }

    public void delete(String login) {
        jdbc.sql("DELETE FROM konta WHERE login = ?").param(login).update();
    }

    public boolean existsOtherAdmin(String scope, String excludedLogin) {
        return jdbc.sql("SELECT 1 FROM konta WHERE rola = 'admin' AND zakres IS NOT DISTINCT FROM ? AND login <> ? LIMIT 1")
                .params(scope, excludedLogin).query(Integer.class).optional().isPresent();
    }

    /**
     * Serializes account changes: taken before the acting admin is loaded, so two admins cannot demote each other
     * at the same time and leave a scope without an administrator.
     */
    public void lockTable() {
        jdbc.sql("LOCK TABLE konta IN SHARE ROW EXCLUSIVE MODE").update();
    }
}
