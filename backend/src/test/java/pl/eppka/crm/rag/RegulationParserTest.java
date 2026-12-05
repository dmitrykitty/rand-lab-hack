package pl.eppka.crm.rag;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.regex.Matcher;
import org.junit.jupiter.api.Test;
import pl.eppka.crm.rag.RegulationParser.ParsedSentence;

class RegulationParserTest {

    private static final String REGULATION = """
            REGULAMIN WSPÓŁPRACY nr 7/2025
            zawarty między Wykonawcą a Hydronet s.c. (Radom)

            § 1. Definicje
            1. Wykonawca przetwarza dane osobowe. Reklamację składa się na piśmie w ciągu 24 dni od dnia wykrycia nieprawidłowości – rozpatrzenie trwa do 14 dni.
            2. Każda ze Stron może wypowiedzieć umowę z zachowaniem 19-miesięcznego okresu wypowiedzenia, ze skutkiem na koniec miesiąca.

            § 9. Reklamacje
            5. Reklamację składa się na piśmie w ciągu 5 dni od dnia wykrycia nieprawidłowości – rozpatrzenie trwa do 14 dni.

            Regulamin obowiązuje od dnia podpisania umowy.""";

    private final RegulationParser parser = new RegulationParser();

    @Test
    void splitsIntoSentencesWithParagraphPointAndOffset() {
        List<ParsedSentence> sentences = parser.parse(REGULATION);

        assertThat(sentences).extracting(ParsedSentence::paragraph, ParsedSentence::point)
                .contains(org.assertj.core.groups.Tuple.tuple("§ 1. Definicje", 1),
                        org.assertj.core.groups.Tuple.tuple("§ 9. Reklamacje", 5));
        assertThat(sentences).filteredOn(s -> s.point() == 1).hasSize(2);
        for (ParsedSentence sentence : sentences) {
            assertThat(REGULATION.substring(sentence.charOffset() - 1)).startsWith(sentence.content());
        }
    }

    @Test
    void doesNotSplitAfterAbbreviationsOfLegalForms() {
        List<ParsedSentence> sentences = parser.parse(
                "§ 2. Przedmiot umowy\n1. Wykonawca świadczy na rzecz Hydronet s.c. usługę „wdrożenie” zgodnie z regulaminem. Dalej.");

        assertThat(sentences).extracting(ParsedSentence::content).containsExactly(
                "Wykonawca świadczy na rzecz Hydronet s.c. usługę „wdrożenie” zgodnie z regulaminem.", "Dalej.");
    }

    @Test
    void contractParametersAreFoundInEverySentence() {
        List<Integer> complaintDeadlines = parser.parse(REGULATION).stream()
                .map(s -> ContractParameter.COMPLAINT_DEADLINE_DAYS.getPattern().matcher(s.content()))
                .filter(Matcher::find)
                .map(m -> Integer.parseInt(m.group(1)))
                .toList();

        assertThat(complaintDeadlines).containsExactly(24, 5);
    }
}
