package pl.eppka.crm.record;

import java.util.Set;

/**
 * One field of a record type: its name in the API, the database column, and the validation rules for writes.
 *
 * @param name          field name in the frontend JSON ("dane")
 * @param column        column in PostgreSQL
 * @param maxLength     maximum length in characters
 * @param required      an empty value is rejected
 * @param kind          how the text is converted before it is stored
 * @param allowedValues closed list of values (empty = free text)
 */
public record FieldSpec(String name, String column, int maxLength, boolean required, Kind kind,
                        Set<String> allowedValues) {

    public enum Kind {
        TEXT,
        /** ISO date YYYY-MM-DD, stored as {@code date}; empty = NULL. */
        DATE,
        /** Non-negative decimal amount below one billion, stored as {@code numeric(15,2)}. */
        AMOUNT,
        /** Written by the server only (attachment metadata). */
        READ_ONLY
    }

    static FieldSpec text(String name, int maxLength, boolean required) {
        return new FieldSpec(name, name, maxLength, required, Kind.TEXT, Set.of());
    }

    static FieldSpec choice(String name, String... values) {
        return new FieldSpec(name, name, 20, true, Kind.TEXT, Set.of(values));
    }

    static FieldSpec date(String name, String column, boolean required) {
        return new FieldSpec(name, column, 10, required, Kind.DATE, Set.of());
    }

    static FieldSpec amount(String name) {
        return new FieldSpec(name, name, 16, true, Kind.AMOUNT, Set.of());
    }

    static FieldSpec readOnly(String name, String column) {
        return new FieldSpec(name, column, 0, false, Kind.READ_ONLY, Set.of());
    }
}
