package pl.eppka.crm.record;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.SqlParameterValue;
import pl.eppka.crm.api.ApiException;

class RecordValidatorTest {

    private final RecordValidator validator = new RecordValidator();
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void acceptsValidOpportunityAndConvertsTypes() {
        Map<String, Object> columns = validator.validate(RecordType.OPPORTUNITIES, data(
                "{\"nazwa\":\"  Szansa \",\"etap\":\"Oferta\",\"wartosc\":\"12.5\",\"dataZamkniecia\":\"2027-01-31\"}"));

        assertThat(columns).containsKeys("nazwa", "etap", "wartosc", "data_zamkniecia");
        assertThat(columns.get("nazwa")).isEqualTo("Szansa");
        assertThat(((SqlParameterValue) columns.get("wartosc")).getValue()).isEqualTo(new BigDecimal("12.5"));
        assertThat(((SqlParameterValue) columns.get("data_zamkniecia")).getValue()).isEqualTo(LocalDate.of(2027, 1, 31));
    }

    @Test
    void emptyOptionalDateIsNull() {
        Map<String, Object> columns = validator.validate(RecordType.CASES, data(
                "{\"tytul\":\"T\",\"status\":\"Nowa\",\"priorytet\":\"Niski\",\"termin\":\"\"}"));

        assertThat(((SqlParameterValue) columns.get("termin")).getValue()).isNull();
        assertThat(columns.get("opis")).isEqualTo("");
    }

    @ParameterizedTest
    @ValueSource(strings = {"abc", "1000000000", "-5", "1,5", ""})
    void rejectsInvalidAmounts(String amount) {
        assertThatThrownBy(() -> validator.validate(RecordType.OPPORTUNITIES,
                data("{\"nazwa\":\"N\",\"etap\":\"Oferta\",\"wartosc\":\"" + amount + "\"}")))
                .isInstanceOf(ApiException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {".5", "7.", "999999999", "0.01"})
    void acceptsAmountsTheLegacyApiAccepted(String amount) {
        validator.validate(RecordType.OPPORTUNITIES,
                data("{\"nazwa\":\"N\",\"etap\":\"Oferta\",\"wartosc\":\"" + amount + "\"}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026-13-01", "20261205", "0000-01-01", "2026-02-30", "2026-1-01"})
    void rejectsInvalidDates(String date) {
        assertThatThrownBy(() -> validator.validate(RecordType.CONTACTS,
                data("{\"data\":\"" + date + "\",\"rodzaj\":\"Telefon\",\"temat\":\"T\"}")))
                .isInstanceOf(ApiException.class)
                .hasMessage("Pole data musi być datą RRRR-MM-DD.");
    }

    @Test
    void reportsFirstProblemInFieldOrder() {
        assertThatThrownBy(() -> validator.validate(RecordType.CLIENTS, data("{\"status\":\"Zły\"}")))
                .hasMessage("Pole nazwa jest wymagane.");
        assertThatThrownBy(() -> validator.validate(RecordType.CLIENTS,
                data("{\"nazwa\":\"N\",\"status\":\"Zły\",\"rodzaj\":\"Firma\"}")))
                .hasMessage("Pole status ma nieprawidłową wartość.");
        assertThatThrownBy(() -> validator.validate(RecordType.CLIENTS,
                data("{\"nazwa\":\"N\",\"nip\":\"" + "1".repeat(21) + "\",\"status\":\"Aktywny\",\"rodzaj\":\"Firma\"}")))
                .hasMessage("Pole nip ma nieprawidłową długość lub zawartość.");
    }

    @Test
    void nonObjectDataMeansEverythingIsMissing() {
        assertThatThrownBy(() -> validator.validate(RecordType.CLIENTS, data("\"text\"")))
                .hasMessage("Pole nazwa jest wymagane.");
    }

    private JsonNode data(String text) {
        try {
            return json.readTree(text);
        } catch (Exception e) {
            throw new IllegalArgumentException(e);
        }
    }
}
