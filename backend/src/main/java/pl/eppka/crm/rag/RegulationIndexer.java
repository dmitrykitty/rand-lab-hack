package pl.eppka.crm.rag;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import pl.eppka.crm.client.Client;
import pl.eppka.crm.client.ClientRepository;
import pl.eppka.crm.client.RegulationChangedEvent;
import pl.eppka.crm.rag.RegulationParser.ParsedSentence;

/**
 * Builds the search index of regulations: sentences with embeddings (pgvector) and contract facts.
 * Runs in the background at startup for regulations whose text changed, and after a client is created or edited.
 * Regulations repeat the same sentences, so an embedding is computed once per distinct text and reused.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RegulationIndexer {

    private static final int EMBEDDING_BATCH = 32;
    /** Part of the stored hash: changing how regulations are split re-indexes everything. */
    private static final String INDEX_VERSION = "2";

    private final ClientRepository clients;
    private final RegulationSentenceRepository sentences;
    private final ContractFactRepository facts;
    private final RegulationIndexStateRepository states;
    private final RegulationParser parser;
    private final EmbeddingModel embeddingModel;
    private final ChatModel chatModel;
    private final TransactionTemplate transaction;
    private volatile boolean initialIndexDone;

    @Async
    @EventListener(ApplicationReadyEvent.class)
    public void indexChangedRegulations() {
        try {
            index(clients.findAll());
            fillMissingEmbeddings();
            warmChatModel();
        } finally {
            initialIndexDone = true;
        }
    }

    private void warmChatModel() {
        try {
            chatModel.call(new Prompt("OK", OllamaChatOptions.builder().numPredict(1).build()));
            log.info("Ollama chat model warmed up");
        } catch (RuntimeException e) {
            log.warn("Ollama chat warm-up unavailable: {}", e.toString());
        }
    }

    /** False until the startup indexing finished; reported by the "regulationIndex" health indicator. */
    public boolean isInitialIndexDone() {
        return initialIndexDone;
    }

    /**
     * Sentences indexed while the embedding model was unavailable have no vector yet (facts and keyword search work
     * without it). Retried every 5 minutes until the model answers.
     */
    @Scheduled(initialDelay = 300_000, fixedDelay = 300_000)
    public void fillMissingEmbeddings() {
        List<String> missing = sentences.findContentsWithoutEmbedding();
        if (missing.isEmpty()) {
            return;
        }
        Map<String, float[]> computed = computeEmbeddings(missing);
        computed.forEach((content, vector) -> transaction.executeWithoutResult(status ->
                sentences.setEmbedding(content, toVector(vector))));
        if (!computed.isEmpty()) {
            log.info("Filled in embeddings of {} distinct sentences", computed.size());
        }
    }

    @Async
    @TransactionalEventListener
    public void onRegulationChanged(RegulationChangedEvent event) {
        clients.findById(event.clientId()).ifPresent(client -> index(List.of(client)));
    }

    private void index(Collection<Client> candidates) {
        List<Client> changed = candidates.stream().filter(this::isOutdated).toList();
        if (changed.isEmpty()) {
            return;
        }
        try {
            long start = System.currentTimeMillis();
            Map<Client, List<ParsedSentence>> parsed = new HashMap<>();
            changed.forEach(client -> parsed.put(client, parser.parse(client.getRegulations())));
            Map<String, float[]> embeddings = embed(parsed.values().stream().flatMap(List::stream)
                    .map(ParsedSentence::content).distinct().toList());
            changed.forEach(client -> transaction.executeWithoutResult(status ->
                    replaceIndex(client, parsed.get(client), embeddings)));
            log.info("Indexed regulations of {} clients ({} distinct sentences, {} with embeddings) in {} ms",
                    changed.size(), parsed.values().stream().flatMap(List::stream).map(ParsedSentence::content)
                            .distinct().count(), embeddings.size(), System.currentTimeMillis() - start);
        } catch (RuntimeException e) {
            log.warn("Regulation indexing failed, search will use the previous index: {}", e.toString());
        }
    }

    private boolean isOutdated(Client client) {
        String hash = sha256(client.getRegulations());
        return states.findById(client.getId()).map(state -> !state.getTextHash().equals(hash))
                .orElse(client.getRegulations() != null && !client.getRegulations().isBlank());
    }

    private void replaceIndex(Client client, List<ParsedSentence> parsed, Map<String, float[]> embeddings) {
        sentences.deleteByClientId(client.getId());  // facts go with them (ON DELETE CASCADE)
        for (ParsedSentence item : parsed) {
            RegulationSentence sentence = new RegulationSentence();
            sentence.setClientId(client.getId());
            sentence.setParagraph(item.paragraph());
            sentence.setPoint(item.point());
            sentence.setCharOffset(item.charOffset());
            sentence.setContent(item.content());
            sentence.setEmbedding(embeddings.get(item.content()));
            sentences.save(sentence);
            for (ContractParameter parameter : ContractParameter.values()) {
                Matcher value = parameter.getPattern().matcher(item.content());
                while (value.find()) {
                    facts.save(new ContractFact(null, client.getId(), parameter, Integer.parseInt(value.group(1)), sentence));
                }
            }
        }
        states.save(new RegulationIndexState(client.getId(), sha256(client.getRegulations()), Instant.now()));
    }

    /** Embeddings for the given texts: reused from the index when already known, otherwise computed by Ollama. */
    private Map<String, float[]> embed(List<String> texts) {
        Map<String, float[]> result = new HashMap<>();
        sentences.findOnePerContent(texts).stream().filter(known -> known.getEmbedding() != null)
                .forEach(known -> result.putIfAbsent(known.getContent(), known.getEmbedding()));
        result.putAll(computeEmbeddings(texts.stream().filter(text -> !result.containsKey(text)).toList()));
        return result;
    }

    /** Asks the model in batches; returns what it managed to compute (nothing when the model is unavailable). */
    private Map<String, float[]> computeEmbeddings(List<String> texts) {
        Map<String, float[]> result = new HashMap<>();
        try {
            for (int from = 0; from < texts.size(); from += EMBEDDING_BATCH) {
                List<String> batch = texts.subList(from, Math.min(from + EMBEDDING_BATCH, texts.size()));
                List<float[]> vectors = embeddingModel.embed(batch);
                for (int i = 0; i < batch.size(); i++) {
                    result.put(batch.get(i), vectors.get(i));
                }
            }
        } catch (RuntimeException e) {
            log.warn("Embedding model unavailable, {} sentences stay without vectors for now: {}",
                    texts.size() - result.size(), e.toString());
        }
        return result;
    }

    static String toVector(float[] embedding) {
        StringBuilder text = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            text.append(i == 0 ? "" : ",").append(embedding[i]);
        }
        return text.append(']').toString();
    }

    private static String sha256(String text) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((INDEX_VERSION + "\n" + Objects.requireNonNullElse(text, "")).getBytes());
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
