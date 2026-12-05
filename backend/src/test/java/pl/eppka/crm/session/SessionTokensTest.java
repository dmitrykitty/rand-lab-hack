package pl.eppka.crm.session;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import pl.eppka.crm.account.Account;

class SessionTokensTest {

    private static final Account ADMIN = new Account("admin", "Admin", "admin", null, "pbkdf2-sha256$1$a$b");
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    private final byte[] key = new byte[32];

    private SessionTokens tokensAt(Instant instant) {
        return new SessionTokens(key, Duration.ofMinutes(30), new ObjectMapper(), Clock.fixed(instant, ZoneOffset.UTC));
    }

    @Test
    void issuedTokenReadsBackAndMatchesTheAccount() {
        SessionTokens tokens = tokensAt(NOW);
        SessionToken token = tokens.read(tokens.issue(ADMIN)).orElseThrow();

        assertThat(token.login()).isEqualTo("admin");
        assertThat(tokens.matches(token, ADMIN)).isTrue();
        assertThat(tokens.needsRefresh(token)).isFalse();
    }

    @Test
    void tamperedTokenIsRejected() {
        SessionTokens tokens = tokensAt(NOW);
        String value = tokens.issue(ADMIN);
        String forged = value.substring(0, value.length() - 1) + (value.endsWith("0") ? "1" : "0");

        assertThat(tokens.read(forged)).isEmpty();
        assertThat(tokens.read("garbage")).isEmpty();
        assertThat(tokens.read(".abc")).isEmpty();
    }

    @Test
    void expiresAfterTtlAndIsRefreshedAfterHalfOfIt() {
        String value = tokensAt(NOW).issue(ADMIN);

        assertThat(tokensAt(NOW.plusSeconds(16 * 60)).read(value))
                .hasValueSatisfying(t -> assertThat(tokensAt(NOW.plusSeconds(16 * 60)).needsRefresh(t)).isTrue());
        assertThat(tokensAt(NOW.plusSeconds(30 * 60)).read(value)).isEmpty();
    }

    @Test
    void changingRoleScopeOrPasswordInvalidatesTheSession() {
        SessionTokens tokens = tokensAt(NOW);
        SessionToken token = tokens.read(tokens.issue(ADMIN)).orElseThrow();

        assertThat(tokens.matches(token, new Account("admin", "Renamed", "admin", null, ADMIN.passwordHash()))).isTrue();
        assertThat(tokens.matches(token, new Account("admin", "Admin", "pracownik", null, ADMIN.passwordHash()))).isFalse();
        assertThat(tokens.matches(token, new Account("admin", "Admin", "admin", "x", ADMIN.passwordHash()))).isFalse();
        assertThat(tokens.matches(token, new Account("admin", "Admin", "admin", null, "other"))).isFalse();
    }
}
