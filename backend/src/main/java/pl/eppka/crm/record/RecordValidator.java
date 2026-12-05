package pl.eppka.crm.record;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.sql.Types;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.jdbc.core.SqlParameterValue;
import org.springframework.stereotype.Component;
import pl.eppka.crm.api.ApiException;
import pl.eppka.crm.api.Texts;

/** Turns the {@code "dane"} object of a create/update request into typed column values, or rejects it. */
@Component
public class RecordValidator {

    private static final Pattern ISO_DATE = Pattern.compile("([0-9]{4})-([0-9]{2})-([0-9]{2})");
    private static final Pattern AMOUNT = Pattern.compile("[0-9]+\\.?[0-9]*|\\.[0-9]+");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("999999999");

    /** Column name -> value, in field order. Text is trimmed; empty optional text is stored as "". */
    public Map<String, Object> validate(RecordType type, JsonNode data) {
        Map<String, Object> columns = new LinkedHashMap<>();
        for (FieldSpec field : type.fields()) {
            JsonNode raw = data.isObject() ? data.get(field.name()) : null;
            String value = Texts.strip(raw != null && raw.isTextual() ? raw.asText() : "");
            if (value.isEmpty() && field.required()) {
                throw invalid(field, "jest wymagane.");
            }
            if (Texts.length(value) > field.maxLength() || Texts.containsNul(value)) {
                throw invalid(field, "ma nieprawidłową długość lub zawartość.");
            }
            if (!field.allowedValues().isEmpty() && !field.allowedValues().contains(value)) {
                throw invalid(field, "ma nieprawidłową wartość.");
            }
            columns.put(field.column(), switch (field.kind()) {
                case DATE -> new SqlParameterValue(Types.DATE, parseDate(field, value));
                case AMOUNT -> new SqlParameterValue(Types.NUMERIC, parseAmount(field, value));
                case TEXT, READ_ONLY -> value;
            });
        }
        return columns;
    }

    private static LocalDate parseDate(FieldSpec field, String value) {
        if (value.isEmpty()) {
            return null;
        }
        Matcher match = ISO_DATE.matcher(value);
        try {
            if (match.matches()) {
                int year = Integer.parseInt(match.group(1));
                if (year >= 1) {
                    return LocalDate.of(year, Integer.parseInt(match.group(2)), Integer.parseInt(match.group(3)));
                }
            }
        } catch (DateTimeException ignored) {
            // falls through to the validation error
        }
        throw invalid(field, "musi być datą RRRR-MM-DD.");
    }

    private static BigDecimal parseAmount(FieldSpec field, String value) {
        if (AMOUNT.matcher(value).matches()) {
            BigDecimal amount = new BigDecimal(value);
            if (amount.compareTo(MAX_AMOUNT) <= 0) {
                return amount;
            }
        }
        throw invalid(field, "musi być kwotą.");
    }

    private static ApiException invalid(FieldSpec field, String problem) {
        return ApiException.badRequest("Pole " + field.name() + " " + problem);
    }
}
