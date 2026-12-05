package pl.eppka.crm.account;

import pl.eppka.crm.record.AccessScope;

/**
 * A row of {@code konta}.
 *
 * @param roleName     role exactly as stored (an unknown value is treated as the least privileged role)
 * @param scope        {@code zakres}: null = sees every client, otherwise only clients assigned to this scope
 * @param passwordHash legacy {@code pbkdf2-sha256$...} hash
 */
public record Account(String login, String displayName, String roleName, String scope, String passwordHash) {

    public Role role() {
        return Role.fromWireName(roleName).orElse(Role.EMPLOYEE);
    }

    public AccessScope accessScope() {
        return AccessScope.of(scope);
    }
}
