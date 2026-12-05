package pl.eppka.crm.repository;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.NoRepositoryBean;
import pl.eppka.crm.entity.ClientRecord;

/**
 * Shared queries for records that belong to a client. "Visible" = the client is in the user's scope
 * (a null scope sees everything); a record outside the scope behaves as if it did not exist.
 */
@NoRepositoryBean
public interface ClientRecordRepository<T extends ClientRecord> extends JpaRepository<T, Integer> {

    String IN_SCOPE = "(:scope is null or r.clientId in (select s.clientId from ClientScope s where s.scope = :scope))";

    @Query("select r from #{#entityName} r where (:clientId is null or r.clientId = :clientId) and " + IN_SCOPE
            + " order by r.id")
    List<T> findVisible(Integer clientId, String scope);

    @Query("select r from #{#entityName} r where r.id = :id and " + IN_SCOPE)
    Optional<T> findVisibleById(Integer id, String scope);
}
