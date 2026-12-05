package pl.eppka.crm.record;

import static pl.eppka.crm.record.FieldSpec.amount;
import static pl.eppka.crm.record.FieldSpec.choice;
import static pl.eppka.crm.record.FieldSpec.date;
import static pl.eppka.crm.record.FieldSpec.readOnly;
import static pl.eppka.crm.record.FieldSpec.text;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Record types of the CRM. Each one is a table; all but {@link #CLIENTS} belong to a client via {@code klient_id}.
 * Field order matters: it is the order of the encrypted legacy JSON keys a, b, c... and of the API output.
 */
public enum RecordType {

    CLIENTS("klienci", List.of(
            text("nazwa", 120, true),
            text("nip", 20, false),
            text("email", 120, false),
            text("telefon", 30, false),
            text("miasto", 60, false),
            text("adres", 160, false),
            choice("status", "Aktywny", "Potencjalny", "Nieaktywny"),
            text("regulamin", 100_000, false),
            choice("rodzaj", "Firma", "Osoba prywatna"))),

    CONTACTS("kontakty", List.of(
            date("data", "data", true),
            choice("rodzaj", "Telefon", "Spotkanie", "E-mail", "Notatka"),
            text("temat", 160, true),
            text("tresc", 2000, false))),

    CASES("sprawy", List.of(
            text("tytul", 160, true),
            text("opis", 2000, false),
            choice("status", "Nowa", "W toku", "Zamknięta"),
            choice("priorytet", "Niski", "Normalny", "Wysoki"),
            date("termin", "termin", false))),

    OPPORTUNITIES("szanse", List.of(
            text("nazwa", 160, true),
            choice("etap", "Nowa", "Kwalifikacja", "Oferta", "Negocjacje", "Wygrana", "Przegrana"),
            amount("wartosc"),
            date("dataZamkniecia", "data_zamkniecia", false))),

    ORDERS("zamowienia", List.of(
            text("numer", 30, true),
            date("data", "data", true),
            text("pozycje", 2000, true),
            amount("wartosc"),
            choice("status", "Nowe", "W realizacji", "Zrealizowane", "Anulowane"))),

    /** Listed like the others, but created and downloaded through dedicated attachment operations. */
    ATTACHMENTS("zalaczniki", List.of(
            readOnly("nazwaPliku", "nazwa_pliku"),
            readOnly("rozmiar", "rozmiar"),
            readOnly("sha256", "sha256")));

    private final String wireName;
    private final List<FieldSpec> fields;

    RecordType(String wireName, List<FieldSpec> fields) {
        this.wireName = wireName;
        this.fields = fields;
    }

    /** Name in the API ({@code "typ"}) and, at the same time, the table name. */
    public String wireName() {
        return wireName;
    }

    public String table() {
        return wireName;
    }

    public List<FieldSpec> fields() {
        return fields;
    }

    public boolean belongsToClient() {
        return this != CLIENTS;
    }

    public boolean isEditable() {
        return this != ATTACHMENTS;
    }

    /** Column holding the client id, used for access scope filtering. */
    public String clientColumn() {
        return belongsToClient() ? "klient_id" : "id";
    }

    public static Optional<RecordType> fromWireName(String name) {
        return Arrays.stream(values()).filter(type -> type.wireName.equals(name)).findFirst();
    }
}
