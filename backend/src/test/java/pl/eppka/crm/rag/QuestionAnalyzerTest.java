package pl.eppka.crm.rag;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import pl.eppka.crm.client.Client;

class QuestionAnalyzerTest {

    private final QuestionAnalyzer analyzer = new QuestionAnalyzer(null);

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            W jakim terminie składa się reklamację?            | COMPLAINT_DEADLINE_DAYS
            Ile trwa rozpatrzenie reklamacji?                  | COMPLAINT_REVIEW_DAYS
            W jakim czasie firma reaguje na awarię?            | RESPONSE_TIME_HOURS
            Jak długo trwa wypowiedzenie umowy?                | NOTICE_PERIOD_MONTHS
            Kiedy trzeba zapłacić fakturę?                     | PAYMENT_TERM_DAYS
            Jaki rabat przysługuje?                            | DISCOUNT_PERCENT
            Do jakiej kwoty Wykonawca ponosi odpowiedzialność? | LIABILITY_CAP_MONTHS
            Kiedy wchodzą w życie zmiany regulaminu?           | CHANGE_NOTICE_DAYS
            """)
    void recognisesTheContractParameterOfAQuestion(String question, ContractParameter expected) {
        assertThat(analyzer.detectParameter(question)).contains(expected);
    }

    @Test
    void openQuestionHasNoParameter() {
        assertThat(analyzer.detectParameter("Kto rozstrzyga spory?")).isEmpty();
    }

    @Test
    void removesTheClientNameInAnyForm() {
        Client client = new Client();
        client.setName("Pensjonat Jakubowski s.c.");

        assertThat(analyzer.withoutClientName("Gdzie pracuje się dla Pensjonatu Jakubowskiego?", client))
                .isEqualTo("Gdzie pracuje się dla");
    }

    @Test
    void keywordsAreAnOrQueryWithPrefixes() {
        assertThat(analyzer.keywords("Jaki jest termin reklamacji?")).isEqualTo("termin:* | reklamacji:*");
    }
}
