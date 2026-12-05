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

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "-", textBlock = """
            w 7 paragrafie znajdz jaka jest siedziba zamawiajacego | 7  | -
            Co jest w § 7?                                       | 7  | -
            Co mówi §7 pkt 2?                                    | 7  | 2
            Jaki rabat jest w paragrafie 9 ust. 4?               | 9  | 4
            Pokaż par. 3, punkt 2                                | 3  | 2
            punkt drugi paragrafu siódmego                       | 7  | 2
            w paragrafie dziesiątym                              | 10 | -
            w paragrafie siodmym, 3 punkt                        | 7  | 3
            § 12.3 regulaminu                                    | 12 | 3
            """)
    void recognisesAPlaceInTheRegulation(String question, int paragraph, Integer point) {
        assertThat(analyzer.detectPlace(question)).contains(new RegulationPlace(paragraph, point));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            W jakim terminie składa się reklamację?
            Wynagrodzenie płatne jest w terminie 7 dni
            Co jest w punkcie 3?
            Jakie są odsetki ustawowe?
            """)
    void questionsWithoutAParagraphHaveNoPlace(String question) {
        assertThat(analyzer.detectPlace(question)).isEmpty();
    }

    @Test
    void separatesThePlaceFromWhatIsAskedAboutIt() {
        Client client = new Client();
        client.setName("Hydronet s.c.");

        assertThat(analyzer.withoutPlace("w 7 paragrafie znajdz jaka jest siedziba zamawiajacego"))
                .isEqualTo("w znajdz jaka jest siedziba zamawiajacego");
        assertThat(analyzer.asksOnlyAboutPlace("Co jest w § 7 pkt 2 u Hydronet s.c.?", client)).isTrue();
        assertThat(analyzer.asksOnlyAboutPlace("Podsumuj paragraf 9", null)).isTrue();
        assertThat(analyzer.asksOnlyAboutPlace("w 7 paragrafie jaka jest siedziba zamawiajacego", client)).isFalse();
    }

    @Test
    void aPlaceContainsOnlyItsOwnParagraphAndPoint() {
        RegulationPlace paragraph = new RegulationPlace(7, null);
        assertThat(paragraph.contains("§ 7. Odpowiedzialność", 3)).isTrue();
        assertThat(paragraph.contains("§ 17. Inne", 3)).isFalse();
        assertThat(new RegulationPlace(7, 2).contains("§ 7. Odpowiedzialność", 3)).isFalse();
        assertThat(paragraph.contains("Nagłówek", null)).isFalse();
    }

    @Test
    void keywordsAreAnOrQueryWithPrefixes() {
        assertThat(analyzer.keywords("Jaki jest termin reklamacji?")).isEqualTo("termin:* | reklamacji:*");
    }
}
