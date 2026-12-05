package pl.eppka.crm.record;

import java.util.List;

/**
 * Which clients an account may see. {@code null} name = all clients; otherwise only clients listed in
 * {@code zakresy} under that name, and only the child records (contacts, cases, ...) of those clients.
 */
public record AccessScope(String name) {

    private static final AccessScope UNRESTRICTED = new AccessScope(null);

    public static AccessScope of(String name) {
        return name == null ? UNRESTRICTED : new AccessScope(name);
    }

    public boolean isUnrestricted() {
        return name == null;
    }

    /** SQL fragment restricting {@code clientColumn} to visible clients (empty when unrestricted). */
    public SqlCondition restrict(String clientColumn) {
        if (isUnrestricted()) {
            return SqlCondition.NONE;
        }
        return new SqlCondition(" AND " + clientColumn + " IN (SELECT klient_id FROM zakresy WHERE zakres = ?)",
                List.of(name));
    }

    /** A piece of WHERE clause with its positional parameters. */
    public record SqlCondition(String sql, List<Object> params) {
        public static final SqlCondition NONE = new SqlCondition("", List.of());
    }
}
