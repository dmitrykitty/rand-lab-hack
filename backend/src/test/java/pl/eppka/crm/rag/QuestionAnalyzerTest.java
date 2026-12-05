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
            Do jakiej kwoty Wykonawca odpowiada wobec klienta? | LIABILITY_CAP_MONTHS
            Ile procent zniżki za płatność z góry?             | DISCOUNT_PERCENT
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

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            A okres wypowiedzenia?                     | true
            I czas reakcji?                            | true
            a co z rabatem?                            | true
            Co z płatnościami?                         | true
            A dlaczego?                                | true
            Hydronet?                                  | true
            Do kiedy?                                  | true
            Kto rozstrzyga spory?                      | false
            Jaki jest okres wypowiedzenia?             | false
            W jakim terminie składa się reklamację?    | false
            Ile trwa rozpatrzenie reklamacji?          | false
            Awaria serwera w nocy — kto ją usuwa i jak szybko? | false
            """)
    void recognisesFollowUpQuestions(String question, boolean followUp) {
        assertThat(analyzer.isFollowUp(question)).isEqualTo(followUp);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            A dla Pensjonatu Jakubowski?                  | true
            A dla Pensjonat Jakubowski s.c.?              | true
            A u Pensjonatu Jakubowskiego?                 | true
            Pensjonat Jakubowski?                         | true
            A jak to wygląda w Pensjonacie Jakubowski?    | true
            A dlaczego u Pensjonatu Jakubowski?           | false
            Kto rozstrzyga spory w Pensjonacie Jakubowski? | false
            """)
    void keepsTheTopicOnlyWhenTheQuestionNamesJustTheClient(String question, boolean onlyClient) {
        Client client = new Client();
        client.setName("Pensjonat Jakubowski s.c.");

        assertThat(analyzer.asksOnlyAboutClient(question, client)).isEqualTo(onlyClient);
    }

    @Test
    void keywordsAreAnOrQueryWithPrefixes() {
        assertThat(analyzer.keywords("Jaki jest termin reklamacji?")).isEqualTo("termin:* | reklamacji:*");
    }
}
