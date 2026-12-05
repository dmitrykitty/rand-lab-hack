package pl.eppka.crm.rag;

import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface RegulationSentenceRepository extends JpaRepository<RegulationSentence, Integer> {

    /** One already indexed row per text, to reuse its embedding (regulations share most sentences). */
    @Query(nativeQuery = true,
            value = "SELECT DISTINCT ON (content) * FROM regulation_sentence WHERE content IN (:contents)")
    List<RegulationSentence> findOnePerContent(Collection<String> contents);

    @Modifying
    @Query("delete from RegulationSentence s where s.clientId = :clientId")
    void deleteByClientId(Integer clientId);

    /**
     * Hybrid search over sentences of visible regulations (optionally of one client, and of one paragraph
     * ({@code paragraphPrefix}, e.g. "§ 7.%") and point of it):
     * <ul>
     * <li>vector: cosine similarity to the question embedding (understands inflection and paraphrases),
     *     only above {@code minSimilarity};</li>
     * <li>keywords: PostgreSQL full-text match (exact words and numbers);</li>
     * </ul>
     * both rankings are merged with Reciprocal Rank Fusion: score = 1/(60 + rank) summed over the lists.
     * Ties (the same template sentence in many regulations) are broken by id, so results are repeatable.
     * {@code embedding} may be null (model unavailable): then only keywords are used.
     */
    @Query(nativeQuery = true, value = """
            WITH candidates AS (
                SELECT s.* FROM regulation_sentence s
                WHERE (CAST(:clientId AS integer) IS NULL OR s.client_id = CAST(:clientId AS integer))
                  AND (CAST(:paragraphPrefix AS text) IS NULL OR s.paragraph LIKE CAST(:paragraphPrefix AS text))
                  AND (CAST(:point AS integer) IS NULL OR s.point = CAST(:point AS integer))
                  AND (CAST(:scope AS text) IS NULL
                       OR s.client_id IN (SELECT z.klient_id FROM zakresy z WHERE z.zakres = CAST(:scope AS text)))
            ),
            by_vector AS (
                SELECT id, row_number() OVER (ORDER BY embedding <=> CAST(:embedding AS vector), id) AS rank
                FROM candidates
                WHERE CAST(:embedding AS text) IS NOT NULL
                  AND 1 - (embedding <=> CAST(:embedding AS vector)) >= :minSimilarity
                ORDER BY embedding <=> CAST(:embedding AS vector), id
                LIMIT 40
            ),
            by_keyword AS (
                SELECT id, row_number() OVER (
                           ORDER BY ts_rank_cd(to_tsvector('simple', content), to_tsquery('simple', :keywords)) DESC, id) AS rank
                FROM candidates
                WHERE :keywords <> '' AND to_tsvector('simple', content) @@ to_tsquery('simple', :keywords)
                ORDER BY rank
                LIMIT 40
            )
            SELECT s.client_id AS "clientId", k.nazwa AS "clientName", s.paragraph AS "paragraph", s.point AS "point",
                   s.char_offset AS "position", s.content AS "text",
                   CASE WHEN CAST(:embedding AS text) IS NULL OR s.embedding IS NULL THEN NULL
                        ELSE 1 - (s.embedding <=> CAST(:embedding AS vector)) END AS "similarity",
                   CASE WHEN v.id IS NOT NULL AND w.id IS NOT NULL THEN 'oba'
                        WHEN v.id IS NOT NULL THEN 'wektor' ELSE 'slowa' END AS "match",
                   COALESCE(1.0 / (60 + v.rank), 0) + COALESCE(1.0 / (60 + w.rank), 0) AS "score"
            FROM regulation_sentence s
            JOIN klienci k ON k.id = s.client_id
            LEFT JOIN by_vector v ON v.id = s.id
            LEFT JOIN by_keyword w ON w.id = s.id
            WHERE v.id IS NOT NULL OR w.id IS NOT NULL
            ORDER BY "score" DESC, s.client_id, s.char_offset
            LIMIT 40
            """)
    List<RegulationFragment> search(String embedding, String keywords, double minSimilarity, Integer clientId,
                                    String paragraphPrefix, Integer point, String scope);

    /** Every sentence of one paragraph (and point) of a client's regulation, in document order. */
    @Query(nativeQuery = true, value = """
            SELECT s.client_id AS "clientId", k.nazwa AS "clientName", s.paragraph AS "paragraph", s.point AS "point",
                   s.char_offset AS "position", s.content AS "text",
                   CAST(NULL AS double precision) AS "similarity", 'miejsce' AS "match"
            FROM regulation_sentence s JOIN klienci k ON k.id = s.client_id
            WHERE s.client_id = :clientId AND s.paragraph LIKE :paragraphPrefix
              AND (CAST(:point AS integer) IS NULL OR s.point = CAST(:point AS integer))
            ORDER BY s.char_offset
            """)
    List<RegulationFragment> findAtPlace(Integer clientId, String paragraphPrefix, Integer point);

    @Query(nativeQuery = true, value = """
            SELECT s.client_id AS "clientId", k.nazwa AS "clientName", s.paragraph AS "paragraph", s.point AS "point",
                   s.char_offset AS "position", s.content AS "text",
                   CAST(NULL AS double precision) AS "similarity", 'fakt' AS "match"
            FROM regulation_sentence s JOIN klienci k ON k.id = s.client_id
            WHERE s.id IN (:ids)
            ORDER BY s.char_offset
            """)
    List<RegulationFragment> findFragments(Collection<Integer> ids);

    @Query(nativeQuery = true, value = "SELECT DISTINCT content FROM regulation_sentence WHERE embedding IS NULL")
    List<String> findContentsWithoutEmbedding();

    @Modifying
    @Query(nativeQuery = true, value = """
            UPDATE regulation_sentence SET embedding = CAST(:embedding AS vector)
            WHERE content = :content AND embedding IS NULL""")
    void setEmbedding(String content, String embedding);

    interface RegulationFragment {
        Integer getClientId();

        String getClientName();

        String getParagraph();

        Integer getPoint();

        Integer getPosition();

        String getText();

        /** Cosine similarity to the question (0–1); null for facts, selections or when the model is unavailable. */
        Double getSimilarity();

        /** How the sentence was found: "wektor", "slowa", "oba", "fakt", "miejsce" or "zaznaczenie". */
        String getMatch();
    }
}
