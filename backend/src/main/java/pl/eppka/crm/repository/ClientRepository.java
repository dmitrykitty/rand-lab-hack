package pl.eppka.crm.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import pl.eppka.crm.entity.Client;

public interface ClientRepository extends JpaRepository<Client, Integer> {

    String IN_SCOPE = "(:scope is null or c.id in (select s.clientId from ClientScope s where s.scope = :scope))";

    @Query("select c from Client c where " + IN_SCOPE + " order by c.id")
    List<Client> findVisible(String scope);

    @Query("select c from Client c where c.id = :id and " + IN_SCOPE)
    Optional<Client> findVisibleById(Integer id, String scope);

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
