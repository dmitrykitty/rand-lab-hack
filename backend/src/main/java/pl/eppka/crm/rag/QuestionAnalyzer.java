package pl.eppka.crm.rag;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.client.Client;
import pl.eppka.crm.client.ClientRepository;
import pl.eppka.crm.client.ClientRepository.NameMatch;
import pl.eppka.crm.common.NotFoundException;

/**
 * Understands what a question is about: which client (chosen in the UI or named in the question), which contract
 * parameter, and which keywords to search for. Regulations are built from the same template for every client,
 * so knowing the client matters more than anything else for a good answer.
 */
@Component
@RequiredArgsConstructor
class QuestionAnalyzer {

    /** A name must match clearly and clearly better than the next one ("Pensjonat Jakubowski" vs "Pensjonat Mazurek"). */
    private static final double MIN_NAME_SCORE = 0.7;
    private static final double MIN_NAME_LEAD = 0.15;
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> STOP_WORDS = Set.of("oraz", "który", "która", "które", "jakie", "jaki", "jaka",
            "jakim", "czego", "jakich", "jest", "można", "może", "według", "ile", "czy", "dla", "się", "jak", "kiedy");
    private static final Set<String> HELP_QUESTIONS = Set.of(
            "co umiesz", "co potrafisz", "co robisz", "co możesz zrobić", "w czym możesz pomóc",
            "w czym możesz mi pomóc", "jakie pytania mogę zadać", "jak działa asystent");

    private final ClientRepository clients;

    boolean asksAboutCapabilities(String question) {
        String text = question.toLowerCase(Locale.ROOT).replaceAll("[?!.,]+$", "").strip().replaceAll("\\s+", " ");
        return HELP_QUESTIONS.contains(text);
    }

    Optional<Client> resolveClient(String question, Integer clientId, Account user) {
        if (clientId != null) {
            return Optional.of(clients.findVisibleById(clientId, user.getScope()).orElseThrow(NotFoundException::new));
        }
        List<NameMatch> matches = clients.findNameMatches(question, user.getScope());
        if (matches.isEmpty() || matches.getFirst().getScore() < MIN_NAME_SCORE) {
            return Optional.empty();
        }
        if (matches.size() > 1 && matches.getFirst().getScore() - matches.get(1).getScore() < MIN_NAME_LEAD) {
            return Optional.empty();
        }
        return clients.findById(matches.getFirst().getId());
    }

    Optional<ContractParameter> detectParameter(String question) {
        String text = question.toLowerCase(Locale.ROOT);
        return Arrays.stream(ContractParameter.values())
                .filter(parameter -> parameter.getQuestionPattern().matcher(text).find())
                .findFirst();
    }

    /**
     * The question without the client's name: once the search is limited to that client, the name only pulls
     * the search towards sentences that mention it. Inflected forms are matched by their first 5 letters.
     */
    String withoutClientName(String question, Client client) {
        Set<String> nameStems = new LinkedHashSet<>();
        Matcher name = WORD.matcher(client.getName().toLowerCase(Locale.ROOT));
        while (name.find()) {
            if (name.group().length() >= 3) {
                nameStems.add(stem(name.group()));
            }
        }
        StringBuilder result = new StringBuilder();
        Matcher words = WORD.matcher(question);
        while (words.find()) {
            if (!nameStems.contains(stem(words.group().toLowerCase(Locale.ROOT)))) {
                result.append(words.group()).append(' ');
            }
        }
        return result.toString().strip();
    }

    private static String stem(String word) {
        return word.length() > 5 ? word.substring(0, 5) : word;
    }

    /** OR query for PostgreSQL full-text search: meaningful words, prefix match for 4+ letters ("reklamac:*"). */
    String keywords(String question) {
        Set<String> terms = new LinkedHashSet<>();
        Matcher words = WORD.matcher(question.toLowerCase(Locale.ROOT));
        while (words.find()) {
            if (words.group().length() >= 3 && !STOP_WORDS.contains(words.group())) {
                terms.add(words.group());
            }
        }
        return terms.stream().limit(24)
                .map(term -> term.length() >= 4 ? term + ":*" : term)
                .collect(Collectors.joining(" | "));
    }
}
