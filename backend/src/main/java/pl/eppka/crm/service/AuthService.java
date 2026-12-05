package pl.eppka.crm.service;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pl.eppka.crm.entity.Account;
import pl.eppka.crm.exception.UnauthorizedException;
import pl.eppka.crm.repository.AccountRepository;
import pl.eppka.crm.security.PasswordHasher;

/**
 * Login with the legacy password hashes and the HTTP session. The session remembers the login and a fingerprint of
 * role, scope and password hash, so changing any of them logs the user out.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private static final String SESSION_LOGIN = "login";
    private static final String SESSION_FINGERPRINT = "fingerprint";
    private static final long FAILED_LOGIN_DELAY_MS = 500;

    private final AccountRepository accounts;
    private final PasswordHasher passwordHasher;

    public Account login(String login, String password, HttpServletRequest request) {
        Account account = authenticate(login, password);
        HttpSession session = request.getSession();
        request.changeSessionId();
        session.setAttribute(SESSION_LOGIN, account.getLogin());
        session.setAttribute(SESSION_FINGERPRINT, fingerprint(account));
        return account;
    }

    public Account currentUser(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session == null || session.getAttribute(SESSION_LOGIN) == null) {
            throw new UnauthorizedException("Zaloguj się.");
        }
        return accounts.findById((String) session.getAttribute(SESSION_LOGIN))
                .filter(account -> fingerprint(account).equals(session.getAttribute(SESSION_FINGERPRINT)))
                .orElseThrow(() -> new UnauthorizedException("Zaloguj się."));
    }

    public void logout(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        if (session != null) {
            session.invalidate();
        }
    }

    private Account authenticate(String login, String password) {
        if (!login.isEmpty() && login.length() <= 30 && !password.isEmpty() && password.length() <= 100) {
            Optional<Account> account = accounts.findById(login);
            if (account.isPresent() && passwordHasher.matches(password, account.get().getPasswordHash())) {
                return account.get();
            }
            if (account.isEmpty()) {
                passwordHasher.simulateCheck(password);
            }
        }
        sleepAfterFailedLogin();
        throw new UnauthorizedException("Nieprawidłowy login lub hasło.");
    }

    private static String fingerprint(Account account) {
        return account.getRole() + "|" + account.getScope() + "|" + account.getPasswordHash();
    }

    private static void sleepAfterFailedLogin() {
        try {
            Thread.sleep(FAILED_LOGIN_DELAY_MS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
