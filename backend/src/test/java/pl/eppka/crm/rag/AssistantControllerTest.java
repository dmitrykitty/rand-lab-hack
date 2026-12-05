package pl.eppka.crm.rag;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.AuthService;
import pl.eppka.crm.api.ApiController;
import pl.eppka.crm.client.Client;
import pl.eppka.crm.client.ClientRepository;
import pl.eppka.crm.common.BadRequestException;
import pl.eppka.crm.common.GlobalExceptionHandler;
import pl.eppka.crm.common.NotFoundException;
import pl.eppka.crm.common.RequestMappingExceptionHandler;
import pl.eppka.crm.common.UnauthorizedException;
import reactor.core.publisher.Flux;

class AssistantControllerTest {

    private final AuthService auth = mock(AuthService.class);
    private final RagService rag = mock(RagService.class);
    private final ClientRepository clients = mock(ClientRepository.class);
    private final Account user = new Account();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new AssistantController(auth, clients, rag),
                    new ApiController(null, null))
            .setControllerAdvice(new AssistantExceptionHandler(), new GlobalExceptionHandler(null),
                    new RequestMappingExceptionHandler()).build();

    @Test
    void emitsMetadataBeforeAnswerChunks() throws Exception {
        when(auth.currentUser(any())).thenReturn(user);
        RagContext context = new RagContext("Co dalej?", 1, "Klient", null, null, List.of(), null);
        when(rag.prepareAssistant("Co dalej?", 1, null, user)).thenReturn(context);
        when(rag.streamAnswer(context)).thenReturn(Flux.just("Pierwszy", " fragment").delayElements(Duration.ofMillis(20)));

        String body = stream();
        assertThat(body.lines().filter(line -> line.startsWith("event:")).toList()).containsExactly(
                "event:kontekst", "event:zrodla", "event:tekst", "event:tekst", "event:koniec");
        assertThat(body).contains("data:{\"tekst\":\"Pierwszy\"}", "data:{\"tekst\":\" fragment\"}");
    }

    @Test
    void reportsModelFailureAfterSources() throws Exception {
        when(auth.currentUser(any())).thenReturn(user);
        RagContext context = new RagContext("Co dalej?", 1, "Klient", null, null, List.of(), null);
        when(rag.prepareAssistant("Co dalej?", 1, null, user)).thenReturn(context);
        when(rag.streamAnswer(context)).thenReturn(Flux.error(new IllegalStateException("test")));

        String body = stream();
        assertThat(body.lines().filter(line -> line.startsWith("event:")).toList())
                .containsExactly("event:kontekst", "event:zrodla", "event:blad");
        assertThat(body).contains("\"kod\":503");
    }

    @Test
    void returnsJsonErrorsEvenWhenTheClientRequestsSse() throws Exception {
        when(auth.currentUser(any())).thenThrow(new UnauthorizedException("Zaloguj się."));
        mvc.perform(question().header("X-CRM", "1")).andExpect(status().isUnauthorized())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON)).andExpect(jsonPath("$.kod").value(401));
        mvc.perform(question()).andExpect(status().isForbidden()).andExpect(jsonPath("$.kod").value(403));
        doReturn(user).when(auth).currentUser(any());
        when(rag.prepareAssistant("Co dalej?", 1, null, user)).thenThrow(new NotFoundException());
        mvc.perform(question().header("X-CRM", "1")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.kod").value(404));
    }

    @Test
    void legacyTransportErrorsKeepTheirWireFormat() throws Exception {
        mvc.perform(get("/api").header("X-CRM", "1")).andExpect(status().isMethodNotAllowed())
                .andExpect(content().string("Method 'GET' is not supported."));
        mvc.perform(post("/api").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden()).andExpect(content().string("Brak naglowka X-CRM"));
    }

    @Test
    void showsTheOriginalRegulationOnlyForAVisibleClient() throws Exception {
        user.setScope("uczestnicy");
        when(auth.currentUser(any())).thenReturn(user);
        Client client = new Client();
        client.setId(8);
        client.setName("Klient");
        client.setRegulations("§ 3\n1. Reklamację składa się w ciągu 5 dni.\n");
        when(clients.findVisibleById(8, "uczestnicy")).thenReturn(Optional.of(client));

        mvc.perform(get("/asystent/api/regulamin").param("klientId", "8"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tekst").value(client.getRegulations()));
        mvc.perform(get("/asystent/api/regulamin").param("klientId", "9"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.kod").value(404));
    }

    @Test
    void answersCapabilityQuestionsWithoutRetrievalOrModelGeneration() {
        ClientRepository clients = mock(ClientRepository.class);
        RegulationSentenceRepository sentences = mock(RegulationSentenceRepository.class);
        ContractFactRepository facts = mock(ContractFactRepository.class);
        EmbeddingModel embeddings = mock(EmbeddingModel.class);
        RagService service = new RagService(new QuestionAnalyzer(clients), sentences, facts, clients, embeddings,
                mock(ChatClient.Builder.class, RETURNS_SELF));

        RagContext context = service.prepareAssistant("CO  UMIESZ?!", null, null, user);
        assertThat(context.sources()).isEmpty();
        assertThat(service.streamAnswer(context).blockFirst()).startsWith("Pomagam analizować regulaminy")
                .doesNotContainPattern("[^\\n]\\n[^\\n]");  // only paragraph breaks, no hard-wrapped lines
        verifyNoInteractions(clients, sentences, facts, embeddings);

        assertThatThrownBy(() -> service.prepareAssistant("Co umiesz?", 1, null, user))
                .isInstanceOf(NotFoundException.class);
    }

    @Test
    void streamsAnAnswerUsingTheSelectedRegulationTextAsItsSource() throws Exception {
        user.setScope("uczestnicy");
        when(auth.currentUser(any())).thenReturn(user);
        Client client = new Client();
        client.setId(8);
        client.setName("Klient");
        String prefix = "📄 Regulamin\r\n§ 3. ";
        String excerpt = "Termin wynosi pięć dni.";
        int position = prefix.length() + 1;
        client.setRegulations(prefix + excerpt + "\nInny punkt.");
        when(clients.findVisibleById(8, "uczestnicy")).thenReturn(Optional.of(client));
        RagService service = new RagService(new QuestionAnalyzer(clients), null, null, clients, null,
                mock(ChatClient.Builder.class, RETURNS_SELF));
        RagContext context = service.prepareSelection("Co oznacza ten termin?", 8, position, excerpt, user);
        assertThat(context.sources()).singleElement().satisfies(source -> {
            assertThat(source.getText()).isEqualTo(excerpt);
            assertThat(source.getPosition()).isEqualTo(position);
        });
        assertThatThrownBy(() -> service.prepareSelection("Pytanie", 8, position + 1, excerpt, user))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.prepareSelection("Pytanie", 9, position, excerpt, user))
                .isInstanceOf(NotFoundException.class);

        when(rag.prepareSelection("Co oznacza ten termin?", 8, position, excerpt, user)).thenReturn(context);
        when(rag.streamAnswer(context)).thenReturn(Flux.just("Pięć dni [1]."));
        MvcResult result = mvc.perform(question().header("X-CRM", "1").content("""
                {"pytanie":"Co oznacza ten termin?","klientId":8,"fragment":{"pozycja":%d,"tekst":"%s"}}
                """.formatted(position, excerpt))).andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(2_000);
        String body = mvc.perform(asyncDispatch(result)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(body).contains("event:zrodla", excerpt, "event:tekst", "Pięć dni [1].", "event:koniec");
    }

    @Test
    void distinguishesKnownContactHoursFromUnspecifiedWeekdays() {
        Client client = new Client();
        client.setId(8);
        client.setName("Klient");
        String selection = """
                Zamawiający zgłasza potrzeby drogą elektroniczną lub telefonicznie, w dni robocze od 8:00 do 16:00.
                Wynagrodzenie płatne jest w terminie 6 dni od doręczenia faktury.""";
        client.setRegulations(selection);
        when(clients.findVisibleById(8, null)).thenReturn(Optional.of(client));
        RagService service = new RagService(new QuestionAnalyzer(clients), null, null, clients, null,
                mock(ChatClient.Builder.class, RETURNS_SELF));

        RagContext context = service.prepareSelection("Jakie dni robocze mamy?", 8, 1, selection, user);
        assertThat(service.streamAnswer(context).blockFirst()).isEqualTo(
                "Fragment [1] podaje godziny 8:00–16:00 w dni robocze. Nie określa, które dni tygodnia są dniami roboczymi.");
        assertThat(service.prepareSelection("Ile dni roboczych na zapłatę?", 8, 1, selection, user).preparedAnswer())
                .isNull();

        String withWeekdays = "Dni robocze obejmują okres od poniedziałku do piątku. " + selection;
        client.setRegulations(withWeekdays);
        assertThat(service.prepareSelection("Jakie są dni robocze?", 8, 1, withWeekdays, user).preparedAnswer())
                .isNull();
    }

    private String stream() throws Exception {
        MvcResult result = mvc.perform(question().header("X-CRM", "1")).andExpect(request().asyncStarted()).andReturn();
        result.getAsyncResult(2_000);
        return mvc.perform(asyncDispatch(result)).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_EVENT_STREAM))
                .andReturn().getResponse().getContentAsString();
    }

    private static MockHttpServletRequestBuilder question() {
        return post("/asystent/api/pytanie").accept(MediaType.TEXT_EVENT_STREAM)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"pytanie":"Co dalej?","klientId":1}
                        """);
    }
}
