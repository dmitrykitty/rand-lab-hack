package pl.eppka.crm.account;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Service;
import pl.eppka.crm.api.ApiException;
import pl.eppka.crm.api.Texts;
import pl.eppka.crm.crypto.PasswordHasher;
import pl.eppka.crm.session.SessionToken;
import pl.eppka.crm.session.SessionTokens;

/**
 * Authentication and account administration.
 *
 * <p>Rules (same as the legacy system): only admins manage accounts; an admin with a scope sees and manages only
 * accounts of that scope and every account they create gets that scope; nobody can delete themselves or take away
 * their own admin role; every scope keeps at least one admin.
 */
@Service
public class AccountService {

    private static final Pattern LOGIN = Pattern.compile("[a-z0-9._-]{3,30}");
    private static final Pattern SCOPE = Pattern.compile("[a-z0-9-]{1,20}");
    private static final int MAX_LOGIN_LENGTH = 30;
    private static final int MAX_NAME_LENGTH = 60;
    private static final int MIN_PASSWORD_LENGTH = 8;
    private static final int MAX_PASSWORD_LENGTH = 100;
    private static final long FAILED_LOGIN_DELAY_MS = 500;

    private final AccountRepository accounts;
    private final PasswordHasher passwordHasher;
    private final SessionTokens sessionTokens;

    public AccountService(AccountRepository accounts, PasswordHasher passwordHasher, SessionTokens sessionTokens) {
        this.accounts = accounts;
        this.passwordHasher = passwordHasher;
        this.sessionTokens = sessionTokens;
    }

    /** Checks login and password; a failure always costs the same time and says nothing about which part was wrong. */
    public Account authenticate(String login, String password) {
        if (Texts.length(login) > 0 && Texts.length(login) <= MAX_LOGIN_LENGTH
                && Texts.length(password) > 0 && Texts.length(password) <= MAX_PASSWORD_LENGTH) {
            Optional<Account> account = accounts.findByLogin(login);
            if (account.isPresent() && passwordHasher.verify(password, account.get().passwordHash())) {
                return account.get();
            }
            if (account.isEmpty()) {
                passwordHasher.simulateVerification(password);
            }
        }
        sleepAfterFailedLogin();
        throw ApiException.unauthorized("Nieprawidłowy login lub hasło.");
    }

    /** The account behind a session, as long as its role, scope and password are unchanged since login. */
    public Optional<Account> resolveSession(SessionToken token) {
        return accounts.findByLogin(token.login()).filter(account -> sessionTokens.matches(token, account));
    }

    public List<AccountView> list(Account admin) {
        return accounts.findAll(admin.scope());
    }

    public void create(Account admin, NewAccount request) {
        String login = request.login();
        if (accounts.findByLogin(login).isPresent()) {
            throw ApiException.badRequest("Taki login już istnieje.");
        }
        if (!LOGIN.matcher(login).matches()) {
            throw ApiException.badRequest("Login musi zawierać od 3 do 30 dozwolonych znaków.");
        }
        String scope = admin.scope() != null ? admin.scope() : emptyToNull(request.scope());
        if (scope != null && !SCOPE.matcher(scope).matches()) {
            throw ApiException.badRequest("Nieprawidłowy zakres.");
        }
        validateDisplayName(request.displayName());
        validateRole(request.role());
        validatePassword(request.password());
        accounts.insert(new Account(login, request.displayName(), request.role(), scope,
                passwordHasher.hash(request.password())));
    }

    public void update(Account admin, AccountChange change) {
        Account existing = findManageable(admin, change.login());
        validateDisplayName(change.displayName());
        validateRole(change.role());
        if (!change.password().isEmpty()) {
            validatePassword(change.password());
        }
        if (existing.login().equals(admin.login()) && !Role.ADMIN.wireName().equals(change.role())) {
            throw ApiException.badRequest("Nie możesz odebrać sobie roli administratora.");
        }
        ensureScopeKeepsAnAdmin(existing, change.role());
        String passwordHash = change.password().isEmpty()
                ? existing.passwordHash() : passwordHasher.hash(change.password());
        accounts.update(existing.login(), change.displayName(), change.role(), passwordHash);
    }

    public void delete(Account admin, String login) {
        Account existing = findManageable(admin, login);
        if (existing.login().equals(admin.login())) {
            throw ApiException.badRequest("Nie możesz usunąć własnego konta.");
        }
        ensureScopeKeepsAnAdmin(existing, null);
        accounts.delete(existing.login());
    }

    private Account findManageable(Account admin, String login) {
        return accounts.findByLogin(login)
                .filter(account -> admin.scope() == null || admin.scope().equals(account.scope()))
                .orElseThrow(ApiException::notFound);
    }

    private void ensureScopeKeepsAnAdmin(Account existing, String newRole) {
        boolean losesAdmin = Role.ADMIN.wireName().equals(existing.roleName())
                && !Role.ADMIN.wireName().equals(newRole);
        if (losesAdmin && !accounts.existsOtherAdmin(existing.scope(), existing.login())) {
            throw ApiException.badRequest("Nie można zmienić roli ani usunąć ostatniego administratora w zakresie.");
        }
    }

    private static void validateDisplayName(String name) {
        if (name.isEmpty() || Texts.length(name) > MAX_NAME_LENGTH || Texts.containsNul(name)) {
            throw ApiException.badRequest("Nazwa jest wymagana (maksymalnie 60 znaków).");
        }
    }

    private static void validateRole(String role) {
        if (Role.fromWireName(role).isEmpty()) {
            throw ApiException.badRequest("Nieprawidłowa rola.");
        }
    }

    private static void validatePassword(String password) {
        int length = Texts.length(password);
        if (length < MIN_PASSWORD_LENGTH || length > MAX_PASSWORD_LENGTH) {
            throw ApiException.badRequest("Hasło musi mieć od 8 do 100 znaków.");
        }
    }

    private static String emptyToNull(String text) {
        return text == null || text.isEmpty() ? null : text;
    }

    private static void sleepAfterFailedLogin() {
        try {
            Thread.sleep(FAILED_LOGIN_DELAY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Input of "kontoDodaj"; text fields are already trimmed where the protocol trims them. */
    public record NewAccount(String login, String displayName, String role, String password, String scope) {
    }

    /** Input of "kontoZmien"; an empty password keeps the current one. */
    public record AccountChange(String login, String displayName, String role, String password) {
    }
}
