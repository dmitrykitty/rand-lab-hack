package pl.eppka.crm.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.verify;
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
import pl.eppka.crm.client.ClientRepository.NameMatch;

/** The three-question scenario of stage G2: the server is stateless, the page sends the previous context. */
class FollowUpQuestionTest {

    private static final String SCOPE = "uczestnicy";

    private final ClientRepository clients = mock(ClientRepository.class);
    private final RegulationSentenceRepository sentences = mock(RegulationSentenceRepository.class);
    private final RagService rag = new RagService(new QuestionAnalyzer(clients), sentences,
            mock(ContractFactRepository.class), clients, mock(EmbeddingModel.class),
            mock(ChatClient.Builder.class, RETURNS_SELF));
    private final Account user = new Account();
    private final Client hydronet = client(1, "Hydronet s.c.");
    private final Client pensjonat = client(2, "Pensjonat Jakubowski s.c.");

    @BeforeEach
    void setUp() {
        user.setScope(SCOPE);
        when(clients.findNameMatches(anyString(), eq(SCOPE))).thenReturn(List.of());
        NameMatch pensjonatMatch = match(2, 0.9);
        when(clients.findNameMatches(eq("A dla Pensjonatu Jakubowski?"), eq(SCOPE))).thenReturn(List.of(pensjonatMatch));
        when(clients.findById(2)).thenReturn(Optional.of(pensjonat));
        when(clients.findVisibleById(1, SCOPE)).thenReturn(Optional.of(hydronet));
        when(clients.findVisibleById(2, SCOPE)).thenReturn(Optional.of(pensjonat));
        when(clients.findVisibleById(3, SCOPE)).thenReturn(Optional.empty());
    }

    @Test
    void newClientKeepsThePreviousTopic() {
        RagContext context = rag.prepareAssistant("A dla Pensjonatu Jakubowski?", null,
                new PreviousQuestion(1, ContractParameter.COMPLAINT_DEADLINE_DAYS), user);

        assertThat(context.clientId()).isEqualTo(2);
        assertThat(context.parameter()).isEqualTo(ContractParameter.COMPLAINT_DEADLINE_DAYS);
        assertThat(context.carried()).containsExactly("parametr");
        // without facts the search looks for the topic, not for the words "A dla"
        verify(sentences).search(any(), eq(analyzerKeywords(ContractParameter.COMPLAINT_DEADLINE_DAYS)), anyDouble(),
                eq(2), isNull(), isNull(), eq(SCOPE));
    }

    @Test
    void newTopicKeepsThePreviousClient() {
        RagContext context = rag.prepareAssistant("A okres wypowiedzenia?", null,
                new PreviousQuestion(2, ContractParameter.COMPLAINT_DEADLINE_DAYS), user);

        assertThat(context.clientId()).isEqualTo(2);
        assertThat(context.parameter()).isEqualTo(ContractParameter.NOTICE_PERIOD_MONTHS);
        assertThat(context.carried()).containsExactly("klient");
    }

    @Test
    void aNewOpenQuestionStartsAfresh() {
        RagContext context = rag.prepareAssistant("Kto rozstrzyga spory?", null,
                new PreviousQuestion(2, ContractParameter.COMPLAINT_DEADLINE_DAYS), user);

        assertThat(context.clientId()).isNull();
        assertThat(context.carried()).isEmpty();
    }

    @Test
    void theClientChosenInTheListWins() {
        RagContext context = rag.prepareAssistant("A okres wypowiedzenia?", 1,
                new PreviousQuestion(2, ContractParameter.COMPLAINT_DEADLINE_DAYS), user);

        assertThat(context.clientId()).isEqualTo(1);
        assertThat(context.carried()).isEmpty();
    }

    @Test
    void aPreviousClientOutsideTheUsersScopeIsIgnored() {
        RagContext context = rag.prepareAssistant("A okres wypowiedzenia?", null, new PreviousQuestion(3, null), user);

        assertThat(context.clientId()).isNull();
        assertThat(context.carried()).isEmpty();
    }

    private String analyzerKeywords(ContractParameter parameter) {
        return new QuestionAnalyzer(null).keywords(parameter.getLabel());
    }

    private static Client client(int id, String name) {
        Client client = new Client();
        client.setId(id);
        client.setName(name);
        return client;
    }

    private static NameMatch match(int id, double score) {
        NameMatch match = mock(NameMatch.class);
        when(match.getId()).thenReturn(id);
        when(match.getScore()).thenReturn(score);
        return match;
    }
}
