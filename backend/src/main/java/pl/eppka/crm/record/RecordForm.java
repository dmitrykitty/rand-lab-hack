package pl.eppka.crm.record;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import pl.eppka.crm.common.BadRequestException;

/**
 * Fields of a record as the frontend sends and receives them (all values are text). A form is validated with
 * Bean Validation, then copied onto the entity with {@link #applyTo}.
 */
public interface RecordForm<E> {

    String DATE = "|(?!0000)\\d{4}-(0[1-9]|1[0-2])-(0[1-9]|[12]\\d|3[01])";
    String AMOUNT = "[0-9]+\\.?[0-9]*|\\.[0-9]+";
    String MAX_AMOUNT = "999999999";

    void applyTo(E entity);

    /** Values are sent as text: null becomes "", amounts keep their scale ("12.50"). */
    static String text(Object value) {
        if (value == null) {
            return "";
        }
        return value instanceof BigDecimal decimal ? decimal.toPlainString() : value.toString();
    }

    static LocalDate parseDate(String field, String value) {
        if (value == null || value.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("Pole " + field + " musi być datą RRRR-MM-DD.");
        }
    }

    static BigDecimal parseAmount(String value) {
        return value == null || value.isEmpty() ? null : new BigDecimal(value);
    }
}
