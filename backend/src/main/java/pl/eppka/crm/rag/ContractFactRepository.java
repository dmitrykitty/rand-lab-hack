package pl.eppka.crm.rag;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface ContractFactRepository extends JpaRepository<ContractFact, Integer> {

    @Query("select f from ContractFact f join fetch f.sentence s"
            + " where f.clientId = :clientId and f.parameter = :parameter order by s.charOffset, f.id")
    List<ContractFact> findForClient(Integer clientId, ContractParameter parameter);

    @Query("select f from ContractFact f join fetch f.sentence s"
            + " where f.clientId = :clientId order by s.charOffset, f.id")
    List<ContractFact> findAllForClient(Integer clientId);
}
