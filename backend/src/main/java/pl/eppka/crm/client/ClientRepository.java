package pl.eppka.crm.client;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ClientRepository extends JpaRepository<Client, Integer> {

    String IN_SCOPE = "(:scope is null or c.id in (select s.clientId from ClientScope s where s.scope = :scope))";

    @Query("select c from Client c where " + IN_SCOPE + " order by c.id")
    List<Client> findVisible(String scope);

    @Query("select c from Client c where c.id = :id and " + IN_SCOPE)
    Optional<Client> findVisibleById(Integer id, String scope);

    @Query("select c from Client c where c.regulations <> '' and " + IN_SCOPE + " order by c.name")
    List<Client> findVisibleWithRegulations(String scope);

    /**
     * Visible clients with a regulation whose name appears in the text, best match first. Legal forms
     * ("Sp. z o.o.", "s.c.", ...) are ignored and trigram similarity tolerates inflection ("Hydronetu").
     */
    @Query(nativeQuery = true, value = """
            SELECT k.id AS "id", k.nazwa AS "name",
                   word_similarity(lower(regexp_replace(k.nazwa,
                       '\\s*(sp\\.\\s*z\\s*o\\.\\s*o\\.|s\\.\\s*c\\.|s\\.\\s*a\\.|sp\\.\\s*j\\.|sp\\.\\s*k\\.)\\s*$', '', 'i')),
                       lower(:text)) AS "score"
            FROM klienci k
            WHERE k.regulamin <> ''
              AND (CAST(:scope AS text) IS NULL
                   OR k.id IN (SELECT z.klient_id FROM zakresy z WHERE z.zakres = CAST(:scope AS text)))
            ORDER BY "score" DESC, k.id
            LIMIT 2
            """)
    List<NameMatch> findNameMatches(String text, String scope);

    interface NameMatch {
        Integer getId();

        String getName();

        Double getScore();
    }
}
