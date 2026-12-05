package pl.eppka.crm.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import pl.eppka.crm.entity.ClientScope;

public interface ClientScopeRepository extends JpaRepository<ClientScope, Integer> {
}
