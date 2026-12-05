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
     * Full-text search in regulations: each regulation is cut into overlapping windows (950 characters every 750),
     * matched against the OR query and ranked with ts_rank_cd. Only clients visible in the scope are searched.
     */
    @Query(nativeQuery = true, value = """
            WITH fragments AS (
                SELECT k.id, k.nazwa, p.start_at, substring(k.regulamin, p.start_at, 950) AS fragment
                FROM klienci k
                CROSS JOIN LATERAL generate_series(1, char_length(k.regulamin), 750) AS p(start_at)
                WHERE k.regulamin <> ''
                  AND (CAST(:scope AS text) IS NULL OR EXISTS (
                      SELECT 1 FROM zakresy z WHERE z.klient_id = k.id AND z.zakres = CAST(:scope AS text)))
            )
            SELECT f.id AS "clientId", f.nazwa AS "clientName", f.start_at AS "position", f.fragment AS "text"
            FROM fragments f
            WHERE to_tsvector('simple', f.nazwa || ' ' || f.fragment) @@ to_tsquery('simple', :query)
            ORDER BY ts_rank_cd(to_tsvector('simple', f.nazwa || ' ' || f.fragment), to_tsquery('simple', :query)) DESC,
                     f.id, f.start_at
            LIMIT 6
            """)
    List<RegulationFragment> searchRegulations(String query, String scope);

    interface RegulationFragment {
        Integer getClientId();

        String getClientName();

        Integer getPosition();

        String getText();
    }
}
