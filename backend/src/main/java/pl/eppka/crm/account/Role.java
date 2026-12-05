package pl.eppka.crm.account;

import java.util.Arrays;
import java.util.Optional;

/** Account roles, ordered by privilege. The wire/database names are the legacy Polish ones. */
public enum Role {
    EMPLOYEE("pracownik"),
    MANAGER("kierownik"),
    ADMIN("admin");

    private final String wireName;

    Role(String wireName) {
        this.wireName = wireName;
    }

    public String wireName() {
        return wireName;
    }

    public boolean atLeast(Role required) {
        return compareTo(required) >= 0;
    }

    public static Optional<Role> fromWireName(String name) {
        return Arrays.stream(values()).filter(role -> role.wireName.equals(name)).findFirst();
    }
}
