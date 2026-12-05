package pl.eppka.crm.rag;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import pl.eppka.crm.api.Texts;
import pl.eppka.crm.record.AccessScope;

/**
 * Keyword search with PostgreSQL full-text search. Regulations are cut on the fly into overlapping windows
 * (950 characters every 750), matched against an OR query of the question's words (prefix match for 4+ letters)
 * and ranked with {@code ts_rank_cd}. Weakness: no Polish stemming, so "reklamacji" does not find "reklamację".
 */
@Component
public class FullTextRegulationRetriever implements RegulationRetriever {

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]+");
    private static final Set<String> STOP_WORDS = Set.of(
            "oraz", "który", "która", "jakie", "czego", "jakich", "jaki", "jest", "można", "moze", "może", "według");
    private static final int MAX_TERMS = 24;
    private static final int MAX_RESULTS = 6;

    private final JdbcClient jdbc;

    public FullTextRegulationRetriever(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<RegulationFragment> retrieve(String question, AccessScope scope) {
        List<String> terms = searchTerms(question);
        if (terms.isEmpty()) {
            return List.of();
        }
        String tsQuery = terms.stream()
                .map(term -> Texts.length(term) >= 4 ? term + ":*" : term)
                .collect(Collectors.joining(" | "));
        List<Object> params = new ArrayList<>(List.of(tsQuery));
        String scopeFilter = "";
        if (!scope.isUnrestricted()) {
            scopeFilter = "AND EXISTS (SELECT 1 FROM zakresy z WHERE z.klient_id = k.id AND z.zakres = ?)";
            params.add(scope.name());
        }
        String sql = """
                WITH question AS (SELECT to_tsquery('simple', ?) AS query),
                fragments AS (
                    SELECT k.id, k.nazwa, p.start_at, substring(k.regulamin, p.start_at, 950) AS fragment
                    FROM klienci k
                    CROSS JOIN LATERAL generate_series(1, char_length(k.regulamin), 750) AS p(start_at)
                    WHERE k.regulamin <> '' %s
                ),
                documents AS (
                    SELECT fragments.*, to_tsvector('simple', nazwa || ' ' || fragment) AS document FROM fragments
                )
                SELECT id, nazwa, start_at, fragment FROM documents CROSS JOIN question
                WHERE document @@ query
                ORDER BY ts_rank_cd(document, query) DESC, id, start_at
                LIMIT %d
                """.formatted(scopeFilter, MAX_RESULTS);
        return jdbc.sql(sql).params(params).query((rs, row) -> new RegulationFragment(
                rs.getInt("id"), rs.getString("nazwa"), rs.getInt("start_at"), rs.getString("fragment"))).list();
    }

    /** Distinct lower-case words of 3+ characters, stop words removed, in order of appearance. */
    static List<String> searchTerms(String question) {
        Set<String> terms = new LinkedHashSet<>();
        Matcher words = WORD.matcher(question.toLowerCase(Locale.ROOT));
        while (words.find()) {
            String word = words.group();
            if (Texts.length(word) >= 3 && !STOP_WORDS.contains(word)) {
                terms.add(word);
            }
        }
        return terms.stream().limit(MAX_TERMS).toList();
    }
}
