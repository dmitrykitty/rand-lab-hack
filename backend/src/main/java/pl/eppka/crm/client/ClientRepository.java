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
}
