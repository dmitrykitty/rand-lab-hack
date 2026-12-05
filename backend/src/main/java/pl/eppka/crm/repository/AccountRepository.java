package pl.eppka.crm.repository;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import pl.eppka.crm.entity.Account;

public interface AccountRepository extends JpaRepository<Account, String> {

    List<Account> findByScope(String scope);

    boolean existsByRoleAndScopeAndLoginNot(String role, String scope, String login);

    /** Serializes account changes, so two admins cannot remove the last admin of a scope at the same time. */
    @Modifying
    @Query(value = "LOCK TABLE konta IN SHARE ROW EXCLUSIVE MODE", nativeQuery = true)
    void lockTable();
}
