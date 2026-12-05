package pl.eppka.crm.rag;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.AuthService;
import pl.eppka.crm.api.ApiError;
import pl.eppka.crm.client.Client;
import pl.eppka.crm.client.ClientRepository;
import pl.eppka.crm.common.BadRequestException;
import pl.eppka.crm.common.NotFoundException;
import pl.eppka.crm.rag.RagAnswer.FactValue;
import pl.eppka.crm.rag.RagAnswer.Facts;
import pl.eppka.crm.rag.RegulationSentenceRepository.RegulationFragment;

@Slf4j
@RestController
@RequestMapping("/asystent/api")
@RequiredArgsConstructor
public class AssistantController {

    private final AuthService auth;
    private final ClientRepository clients;
    private final RagService rag;

    @GetMapping(path = "/klienci", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ClientOption> clients(HttpServletRequest request) {
        Account user = auth.currentUser(request);
        return clients.findVisibleWithRegulations(user.getScope()).stream()
                .map(client -> new ClientOption(client.getId(), client.getName())).toList();
    }

    @GetMapping(path = "/fakty", produces = MediaType.APPLICATION_JSON_VALUE)
    public List<ParameterFacts> facts(@RequestParam("klientId") Integer clientId, HttpServletRequest request) {
        Account user = auth.currentUser(request);
        return rag.clientFacts(clientId, user).entrySet().stream()
                .map(entry -> ParameterFacts.from(entry.getKey(), entry.getValue())).toList();
    }

    @GetMapping(path = "/regulamin", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Regulation> regulation(@RequestParam("klientId") Integer clientId, HttpServletRequest request) {
        Account user = auth.currentUser(request);
        Client client = clients.findVisibleById(clientId, user.getScope())
                .filter(found -> found.getRegulations() != null && !found.getRegulations().isBlank())
                .orElseThrow(NotFoundException::new);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(new Regulation(client.getId(), client.getName(), client.getRegulations()));
    }

    @PostMapping(path = "/pytanie", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> ask(@RequestHeader("X-CRM") String csrfHeader,
                                            @RequestBody Question body, HttpServletRequest request) {
        Account user = auth.currentUser(request);
        String question = body.pytanie() != null && body.pytanie().isTextual() ? body.pytanie().textValue().strip() : "";
        if (question.isEmpty() || question.length() > 500 || question.contains("\0")) {
            throw new BadRequestException("Wpisz pytanie o długości do 500 znaków.");
        }
        JsonNode client = body.klientId();
        if (client != null && !client.isNull() && (!client.isIntegralNumber() || !client.canConvertToInt())) {
            throw new BadRequestException("Nieprawidłowy identyfikator klienta.");
        }
        Integer clientId = client == null || client.isNull() ? null : client.intValue();
        RagContext context = prepare(question, clientId, body.fragment(), previous(body.poprzedni()), user);
        List<Source> sources = IntStream.range(0, context.sources().size())
                .mapToObj(index -> Source.from(index + 1, context.sources().get(index))).toList();
        List<ServerSentEvent<Object>> prefix = new ArrayList<>();
        prefix.add(event("kontekst", new Context(context.clientId(), context.clientName(), context.parameter(),
                context.carried(), context.place() == null ? null : context.place().label())));
        prefix.add(event("zrodla", sources));
        if (context.facts() != null) {
            prefix.add(event("fakty", ParameterFacts.from(context.parameter(), context.facts())));
        }
        if (context.warning() != null) {
            prefix.add(event("ostrzezenie", new Text(context.warning())));
        }
        return Flux.concat(Flux.fromIterable(prefix), rag.streamAnswer(context)
                .map(chunk -> event("tekst", new Text(chunk)))
                .concatWithValues(event("koniec", Map.of()))
                .onErrorResume(error -> {
                    log.warn("Streaming answer failed: {}", error.toString());
                    return Flux.just(event("blad", new ApiError(503, RagService.MODEL_ERROR)));
                }));
    }

    private RagContext prepare(String question, Integer clientId, Fragment fragment, PreviousQuestion previous,
                               Account user) {
        if (fragment == null) {
            return rag.prepareAssistant(question, clientId, previous, user);
        }
        JsonNode position = fragment.pozycja();
        JsonNode text = fragment.tekst();
        if (clientId == null || position == null || !position.isIntegralNumber() || !position.canConvertToInt()
                || text == null || !text.isTextual()) {
            throw new BadRequestException("Nieprawidłowy zaznaczony fragment regulaminu.");
        }
        return rag.prepareSelection(question, clientId, position.intValue(), text.textValue(), user);
    }

    /** The previous question only helps to understand a follow-up, so a malformed one is ignored, not rejected. */
    private static PreviousQuestion previous(Previous previous) {
        if (previous == null) {
            return null;
        }
        JsonNode client = previous.klientId();
        Integer clientId = client != null && client.isIntegralNumber() && client.canConvertToInt() ? client.intValue() : null;
        JsonNode name = previous.parametr();
        ContractParameter parameter = name != null && name.isTextual()
                ? Arrays.stream(ContractParameter.values()).filter(value -> value.name().equals(name.textValue()))
                        .findFirst().orElse(null)
                : null;
        return clientId == null && parameter == null ? null : new PreviousQuestion(clientId, parameter);
    }

    private static ServerSentEvent<Object> event(String name, Object data) {
        return ServerSentEvent.builder(data).event(name).build();
    }

    record Question(JsonNode pytanie, JsonNode klientId, Fragment fragment, Previous poprzedni) {}

    /** What the previous answer's "kontekst" event said: {"klientId": 12, "parametr": "NOTICE_PERIOD_MONTHS"}. */
    record Previous(JsonNode klientId, JsonNode parametr) {}

    record Fragment(JsonNode pozycja, JsonNode tekst) {}

    record ClientOption(Integer id, String nazwa) {}

    record Regulation(Integer klientId, String klient, String tekst) {}

    /**
     * @param przeniesione what was taken from the previous question: "klient", "parametr"
     * @param miejsce      the paragraph (and point) the question points at, e.g. "§ 7 pkt 2"
     */
    private record Context(Integer klientId, String klient, ContractParameter parametr, List<String> przeniesione,
                           String miejsce) {}

    record ParameterFacts(ContractParameter parametr, String etykieta, String jednostka,
                          List<FactValue> wartosci, boolean sprzeczne) {
        static ParameterFacts from(ContractParameter parameter, Facts facts) {
            return new ParameterFacts(parameter, facts.label(), facts.unit(), facts.values(), !facts.consistent());
        }
    }

    /** @param trafnosc similarity to the question rounded to 0.01 (null when not measured); @param dopasowanie how it was found */
    private record Source(int numer, Integer klientId, String klient, String paragraf,
                          Integer punkt, Integer pozycja, String tekst, Double trafnosc, String dopasowanie) {
        static Source from(int number, RegulationFragment fragment) {
            Double similarity = fragment.getSimilarity() == null ? null
                    : Math.round(fragment.getSimilarity() * 100) / 100.0;
            return new Source(number, fragment.getClientId(), fragment.getClientName(), fragment.getParagraph(),
                    fragment.getPoint(), fragment.getPosition(), fragment.getText(), similarity, fragment.getMatch());
        }
    }

    private record Text(String tekst) {}
}
