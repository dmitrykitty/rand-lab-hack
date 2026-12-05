package pl.eppka.crm.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.client.Client;
import pl.eppka.crm.client.ClientRepository;
import pl.eppka.crm.rag.RagAnswer.FactValue;

/** Questions that point at a paragraph or a point of the regulation: "w 7 paragrafie", "§ 7 pkt 3". */
class PlaceQuestionTest {

    private static final String SCOPE = "uczestnicy";

    private final ClientRepository clients = mock(ClientRepository.class);
    private final RegulationSentenceRepository sentences = mock(RegulationSentenceRepository.class);
    private final ContractFactRepository facts = mock(ContractFactRepository.class);
    private final EmbeddingModel embeddings = mock(EmbeddingModel.class);
    private final RagService rag = new RagService(new QuestionAnalyzer(clients), sentences, facts, clients, embeddings,
            mock(ChatClient.Builder.class, RETURNS_SELF));
    private final Account user = new Account();

    @BeforeEach
    void setUp() {
        user.setScope(SCOPE);
        Client client = new Client();
        client.setId(10);
        client.setName("Biuro Podróży Ostrowski s.c.");
        when(clients.findVisibleById(10, SCOPE)).thenReturn(Optional.of(client));
        when(clients.findNameMatches(anyString(), eq(SCOPE))).thenReturn(List.of());
    }

    @Test
    void searchesOnlyInTheNamedParagraphWithoutASimilarityThreshold() {
        RagContext context = rag.prepareAssistant("w 7 paragrafie znajdz jaka jest siedziba zamawiajacego", 10, null, user);

        assertThat(context.place()).isEqualTo(new RegulationPlace(7, null));
        verify(sentences).search(any(), anyString(), eq(-1.0), eq(10), eq("§ 7.%"), isNull(), eq(SCOPE));
    }

    @Test
    void aQuestionAboutThePlaceItselfGetsTheWholePlaceInOrder() {
        RegulationSentenceRepository.RegulationFragment first = mock(RegulationSentenceRepository.RegulationFragment.class);
        when(first.getText()).thenReturn("Czas reakcji na zgłoszenie wynosi do 26 godzin roboczych.");
        when(first.getClientId()).thenReturn(10);
        when(sentences.findAtPlace(10, "§ 7.%", 2)).thenReturn(List.of(first));

        RagContext context = rag.prepareAssistant("Co jest w § 7 pkt 2?", 10, null, user);

        assertThat(context.preparedAnswer()).isEqualTo("§ 7 pkt 2 regulaminu klienta Biuro Podróży Ostrowski s.c. "
                + "zawiera 1 zapis:\n[1] Czas reakcji na zgłoszenie wynosi do 26 godzin roboczych.");
        verifyNoInteractions(embeddings);
    }

    @Test
    void factsAreLimitedToThePlace() {
        when(facts.findForClient(10, ContractParameter.RESPONSE_TIME_HOURS)).thenReturn(List.of(
                fact(1, "§ 2. Zasady", 3, 25), fact(2, "§ 7. Odpowiedzialność", 3, 26), fact(3, "§ 7. Odpowiedzialność", 5, 14)));

        RagContext context = rag.prepareAssistant("Jaki jest czas reakcji w § 7?", 10, null, user);

        assertThat(context.facts().values()).extracting(FactValue::value).containsExactly(26, 14);
        assertThat(context.preparedAnswer()).startsWith("Czas reakcji na zgłoszenie w § 7 regulaminu klienta")
                .contains("26 i 14 godz. roboczych (pkt 3, pkt 5)");
    }

    @Test
    void saysWhereTheParameterIsWhenThePlaceDoesNotMentionIt() {
        when(facts.findForClient(10, ContractParameter.RESPONSE_TIME_HOURS))
                .thenReturn(List.of(fact(1, "§ 2. Zasady", 3, 25)));

        RagContext context = rag.prepareAssistant("Czas reakcji w § 4 pkt 1?", 10, null, user);

        assertThat(context.preparedAnswer()).contains("W § 4 pkt 1 regulaminu klienta", "nie ma zapisu",
                "Regulamin podaje go w: § 2 pkt 3.");
    }

    @Test
    void aPlaceWithoutAClientAsksForTheClient() {
        RagContext context = rag.prepareAssistant("Co jest w § 7?", null, null, user);

        assertThat(context.preparedAnswer()).contains("Wskaż klienta");
        verifyNoInteractions(sentences);
    }

    private static ContractFact fact(int id, String paragraph, int point, int value) {
        RegulationSentence sentence = new RegulationSentence();
        sentence.setId(id);
        sentence.setParagraph(paragraph);
        sentence.setPoint(point);
        sentence.setContent("Czas reakcji na zgłoszenie wynosi do " + value + " godzin roboczych.");
        sentence.setCharOffset(id * 100);
        ContractFact fact = new ContractFact();
        fact.setParameter(ContractParameter.RESPONSE_TIME_HOURS);
        fact.setValue(value);
        fact.setSentence(sentence);
        return fact;
    }
}
