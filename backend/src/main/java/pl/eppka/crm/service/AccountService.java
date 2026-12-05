package pl.eppka.crm.service;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.eppka.crm.dto.AccountView;
import pl.eppka.crm.entity.Account;
import pl.eppka.crm.exception.BadRequestException;
import pl.eppka.crm.exception.ForbiddenException;
import pl.eppka.crm.exception.NotFoundException;
import pl.eppka.crm.repository.AccountRepository;
import pl.eppka.crm.security.PasswordHasher;

/**
 * Account administration (admins only). An admin with a scope manages only accounts of that scope and every account
 * they create gets the same scope. Nobody can delete themselves or drop their own admin role, and every scope keeps
 * at least one admin.
 */
@Service
@RequiredArgsConstructor
public class AccountService {

    private static final Set<String> ROLES = Set.of("pracownik", Account.MANAGER, Account.ADMIN);

    private final AccountRepository accounts;
    private final PasswordHasher passwordHasher;

    public List<AccountView> list(Account admin) {
        requireAdmin(admin);
        List<Account> visible = admin.getScope() == null ? accounts.findAll() : accounts.findByScope(admin.getScope());
        return visible.stream().sorted(Comparator.comparing(Account::getLogin)).map(AccountView::from).toList();
    }

    @Transactional
    public void create(Account admin, String login, String displayName, String role, String password, String scope) {
        requireAdmin(admin);
        accounts.lockTable();
        if (accounts.existsById(login)) {
            throw new BadRequestException("Taki login już istnieje.");
        }
        if (!login.matches("[a-z0-9._-]{3,30}")) {
            throw new BadRequestException("Login musi zawierać od 3 do 30 dozwolonych znaków.");
        }
        String newScope = admin.getScope() != null ? admin.getScope() : (scope.isEmpty() ? null : scope);
        if (newScope != null && !newScope.matches("[a-z0-9-]{1,20}")) {
            throw new BadRequestException("Nieprawidłowy zakres.");
        }
        validate(displayName, role, password, true);
        accounts.save(new Account(login, displayName, role, newScope, passwordHasher.hash(password)));
    }

    @Transactional
    public void update(Account admin, String login, String displayName, String role, String password) {
        requireAdmin(admin);
        accounts.lockTable();
        Account account = findManageable(admin, login);
        validate(displayName, role, password, false);
        if (account.getLogin().equals(admin.getLogin()) && !Account.ADMIN.equals(role)) {
            throw new BadRequestException("Nie możesz odebrać sobie roli administratora.");
        }
        requireAnotherAdminIfDemoted(account, role);
        account.setDisplayName(displayName);
        account.setRole(role);
        if (!password.isEmpty()) {
            account.setPasswordHash(passwordHasher.hash(password));
        }
    }

    @Transactional
    public void delete(Account admin, String login) {
        requireAdmin(admin);
        accounts.lockTable();
        Account account = findManageable(admin, login);
        if (account.getLogin().equals(admin.getLogin())) {
            throw new BadRequestException("Nie możesz usunąć własnego konta.");
        }
        requireAnotherAdminIfDemoted(account, null);
        accounts.delete(account);
    }

    private Account findManageable(Account admin, String login) {
        return accounts.findById(login)
                .filter(account -> admin.getScope() == null || admin.getScope().equals(account.getScope()))
                .orElseThrow(NotFoundException::new);
    }

    private void requireAnotherAdminIfDemoted(Account account, String newRole) {
        boolean losesAdmin = account.isAdmin() && !Account.ADMIN.equals(newRole);
        if (losesAdmin && !accounts.existsByRoleAndScopeAndLoginNot(Account.ADMIN, account.getScope(), account.getLogin())) {
            throw new BadRequestException("Nie można zmienić roli ani usunąć ostatniego administratora w zakresie.");
        }
    }

    private static void validate(String displayName, String role, String password, boolean passwordRequired) {
        if (displayName.isEmpty() || displayName.length() > 60 || displayName.contains("\0")) {
            throw new BadRequestException("Nazwa jest wymagana (maksymalnie 60 znaków).");
        }
        if (!ROLES.contains(role)) {
            throw new BadRequestException("Nieprawidłowa rola.");
        }
        if ((passwordRequired || !password.isEmpty()) && (password.length() < 8 || password.length() > 100)) {
            throw new BadRequestException("Hasło musi mieć od 8 do 100 znaków.");
        }
    }

    private static void requireAdmin(Account account) {
        if (!account.isAdmin()) {
            throw new ForbiddenException();
        }
    }
}
