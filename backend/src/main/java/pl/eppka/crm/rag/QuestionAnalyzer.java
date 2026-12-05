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
import java.util.stream.Stream;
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
    /** "A okres wypowiedzenia?", "I czas reakcji?", "A co z rabatem?" continue the previous question. */
    private static final Pattern FOLLOW_UP_START = Pattern.compile("^(?:a|i|oraz|to|co z|jak z)\\b",
            Pattern.UNICODE_CHARACTER_CLASS);
    private static final Set<String> QUESTION_WORDS = Set.of("jaki", "jaka", "jakie", "jakim", "jakiej", "jakich",
            "kto", "co", "gdzie", "kiedy", "ile", "czy", "jak", "dlaczego", "czemu", "który", "która", "które");
    private static final int SHORT_QUESTION_WORDS = 4;
    /** Words that may surround a client's name in "A dla Pensjonatu Jakubowski?" without changing the topic. */
    private static final Set<String> CLIENT_ONLY_FILLER = Set.of("a", "i", "oraz", "to", "dla", "u", "w", "przy",
            "co", "z", "ze", "jak", "tak", "samo", "też", "również", "tym", "tego", "wygląda", "jest", "ma",
            "klient", "klienta", "kliencie", "firma", "firmy", "firmie", "przypadku", "regulaminie");

    /* Places in a regulation: "§ 7", "par. 7", "paragraf 7", "w 7 paragrafie", "w paragrafie siódmym"; "pkt 2", "ust. 2",
       "punkt 2", "2 punkt", "w punkcie drugim"; "§ 7.2". Ordinals with and without Polish letters ("siodmym"). */
    private static final String ORDINAL = "(pierwsz|drug|trzec|czwart|piąt|piat|szóst|szost|siódm|siodm|ósm|osm|"
            + "dziewiąt|dziewiat|dziesiąt|dziesiat|jedenast|dwunast|trzynast|czternast|piętnast|pietnast)\\p{L}*";
    private static final List<String> ORDINAL_STEMS = List.of("pierwsz", "drug", "trzec", "czwart", "piąt|piat",
            "szóst|szost", "siódm|siodm", "ósm|osm", "dziewiąt|dziewiat", "dziesiąt|dziesiat", "jedenast", "dwunast",
            "trzynast", "czternast", "piętnast|pietnast");
    private static final int FLAGS = Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.UNICODE_CHARACTER_CLASS;
    private static final Pattern PARAGRAPH_AND_POINT = Pattern.compile("§\\s*(\\d+)\\.(\\d+)\\b", FLAGS);
    private static final String POINT_WORD = "(?:punkt|ustęp|ustep)\\p{L}*";
    /* In priority order: "punkt drugi paragrafu siódmego" — "paragrafu siódmego" wins over "drugi paragrafu". */
    private static final List<Pattern> PARAGRAPH = Stream.of("§\\s*(\\d+)", "\\bpar\\.\\s*(\\d+)",
                    "\\bparagraf\\p{L}*\\s+(?:nr\\.?\\s*)?(\\d+)", "\\bparagraf\\p{L}*\\s+" + ORDINAL,
                    "\\b(\\d+)\\.?\\s+paragraf\\p{L}*", "\\b" + ORDINAL + "\\s+paragraf\\p{L}*")
            .map(regex -> Pattern.compile(regex, FLAGS)).toList();
    private static final List<Pattern> POINT = Stream.of("\\b(?:pkt|ust)\\.?\\s*(\\d+)",
                    "\\b" + POINT_WORD + "\\s+(?:nr\\.?\\s*)?(\\d+)", "\\b" + POINT_WORD + "\\s+" + ORDINAL,
                    "\\b(\\d+)\\.?\\s+" + POINT_WORD, "\\b" + ORDINAL + "\\s+" + POINT_WORD)
            .map(regex -> Pattern.compile(regex, FLAGS)).toList();
    /** Words of "Co jest w § 7 pkt 2?", "Pokaż § 7", "Podsumuj paragraf 9" — a question about a place, not a topic. */
    private static final Set<String> PLACE_ONLY_FILLER = Set.of("co", "jest", "są", "w", "we", "z", "ze", "i", "a", "o",
            "czym", "mówi", "mowi", "zawiera", "treść", "tresc", "pokaż", "pokaz", "znajdź", "znajdz", "przeczytaj",
            "streść", "stresc", "podsumuj", "napisane", "napisano", "jak", "brzmi", "regulamin", "regulaminu",
            "regulaminie", "klient", "klienta", "dla", "u", "mi", "tam", "to", "tego", "się", "sie", "proszę", "prosze",
            "wyświetl", "wyswietl", "zapis", "zapisy", "zapisane", "umowy", "umowie", "jaki", "jaka", "jakie",
            "dokładnie", "dokladnie", "cały", "caly", "całą", "cala", "ma", "mamy");

    private final ClientRepository clients;

    boolean asksAboutCapabilities(String question) {
        String text = question.toLowerCase(Locale.ROOT).replaceAll("[?!.,]+$", "").strip().replaceAll("\\s+", " ");
        return HELP_QUESTIONS.contains(text);
    }

    /**
     * A question that continues the previous one instead of starting a new topic: it starts with a conjunction
     * ("A okres wypowiedzenia?") or is short and does not start with a question word ("Hydronet?").
     */
    boolean isFollowUp(String question) {
        String text = normalized(question);
        if (FOLLOW_UP_START.matcher(text).find()) {
            return true;
        }
        List<String> words = words(text);
        return !words.isEmpty() && words.size() <= SHORT_QUESTION_WORDS && !QUESTION_WORDS.contains(words.getFirst());
    }

    /** "A dla Pensjonatu Jakubowski?": the question names the client and nothing else, so the topic stays. */
    boolean asksOnlyAboutClient(String question, Client client) {
        Set<String> nameWords = Set.copyOf(words(normalized(client.getName())));  // short parts: "s.c.", "S.A."
        return words(normalized(withoutClientName(question, client))).stream()
                .allMatch(word -> CLIENT_ONLY_FILLER.contains(word) || nameWords.contains(word));
    }

    private static String normalized(String question) {
        return question.toLowerCase(Locale.ROOT).strip().replaceAll("\\s+", " ");
    }

    private static List<String> words(String text) {
        return WORD.matcher(text).results().map(match -> match.group()).toList();
    }

    /** The paragraph (and point) the question points at; a point without a paragraph is not a place. */
    Optional<RegulationPlace> detectPlace(String question) {
        Matcher both = PARAGRAPH_AND_POINT.matcher(question);
        if (both.find()) {
            return Optional.of(new RegulationPlace(Integer.parseInt(both.group(1)), Integer.parseInt(both.group(2))));
        }
        Integer paragraph = number(PARAGRAPH, question);
        return paragraph == null ? Optional.empty()
                : Optional.of(new RegulationPlace(paragraph, number(POINT, question)));
    }

    /** The question without "§ 7 pkt 2", so that the numbers do not steer the search. */
    String withoutPlace(String question) {
        String text = PARAGRAPH_AND_POINT.matcher(question).replaceAll(" ");
        for (Pattern pattern : PARAGRAPH) {
            text = pattern.matcher(text).replaceAll(" ");
        }
        for (Pattern pattern : POINT) {
            text = pattern.matcher(text).replaceAll(" ");
        }
        return text.replaceAll("\\s+", " ").strip();
    }

    /** "Co jest w § 7 pkt 2 u Hydronet s.c.?" asks for the place itself: nothing to search for besides it. */
    boolean asksOnlyAboutPlace(String question, Client client) {
        String text = withoutPlace(question);
        if (client != null) {
            text = withoutClientName(text, client);
        }
        Set<String> nameWords = client == null ? Set.of() : Set.copyOf(words(normalized(client.getName())));
        return words(normalized(text)).stream()
                .allMatch(word -> PLACE_ONLY_FILLER.contains(word) || nameWords.contains(word));
    }

    /** The number of the first pattern that matches: digits or an ordinal ("siódmym" = 7). */
    private static Integer number(List<Pattern> patterns, String question) {
        for (Pattern pattern : patterns) {
            Matcher matcher = pattern.matcher(question);
            if (!matcher.find()) {
                continue;
            }
            String value = matcher.group(1);
            if (value.chars().allMatch(Character::isDigit)) {
                return Integer.parseInt(value);
            }
            String lower = value.toLowerCase(Locale.ROOT);
            for (int index = 0; index < ORDINAL_STEMS.size(); index++) {
                if (lower.matches("(?:" + ORDINAL_STEMS.get(index) + ").*")) {
                    return index + 1;
                }
            }
        }
        return null;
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
