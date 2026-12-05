package pl.eppka.crm.session;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.util.Arrays;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import pl.eppka.crm.account.Account;

/**
 * Stateless sessions: {@code Base64url(JSON payload) + "." + hex(HMAC-SHA256(key, payload))}.
 * Nothing is stored on the server; the HMAC key ({@code CRM_SESSION_KEY}) makes the cookie unforgeable.
 */
public final class SessionTokens {

    private static final String MAC_ALGORITHM = "HmacSHA256";

    private final byte[] key;
    private final Duration ttl;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public SessionTokens(byte[] key, Duration ttl, ObjectMapper objectMapper, Clock clock) {
        this.key = key.clone();
        this.ttl = ttl;
        this.objectMapper = objectMapper;
        this.clock = clock;
    }

    public String issue(Account account) {
        SessionToken token = new SessionToken(account.login(), fingerprint(account), now() + ttl.toSeconds());
        try {
            byte[] payload = objectMapper.writeValueAsBytes(token);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(payload) + "." + sign(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Cannot serialize session", e);
        }
    }

    /** Returns the token if the signature is valid and it has not expired. */
    public Optional<SessionToken> read(String cookieValue) {
        int dot = cookieValue.indexOf('.');
        if (dot <= 0) {
            return Optional.empty();
        }
        try {
            byte[] payload = Base64.getUrlDecoder().decode(cookieValue.substring(0, dot));
            byte[] signature = cookieValue.substring(dot + 1).getBytes(StandardCharsets.US_ASCII);
            if (!MessageDigest.isEqual(signature, sign(payload).getBytes(StandardCharsets.US_ASCII))) {
                return Optional.empty();
            }
            SessionToken token = objectMapper.readValue(payload, SessionToken.class);
            return token.login() != null && token.expiresAt() > now() ? Optional.of(token) : Optional.empty();
        } catch (IllegalArgumentException | IOException e) {
            return Optional.empty();
        }
    }

    /** A token past half of its lifetime is reissued, so active users are not logged out. */
    public boolean needsRefresh(SessionToken token) {
        return token.expiresAt() - now() < ttl.toSeconds() / 2;
    }

    public boolean matches(SessionToken token, Account account) {
        return MessageDigest.isEqual(token.fingerprint().getBytes(StandardCharsets.UTF_8),
                fingerprint(account).getBytes(StandardCharsets.UTF_8));
    }

    static String fingerprint(Account account) {
        try {
            byte[] data = new ObjectMapper().writeValueAsBytes(
                    Arrays.asList(account.roleName(), account.scope(), account.passwordHash()));
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (JsonProcessingException | GeneralSecurityException e) {
            throw new IllegalStateException("Cannot compute session fingerprint", e);
        }
    }

    private String sign(byte[] payload) {
        try {
            Mac mac = Mac.getInstance(MAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, MAC_ALGORITHM));
            return HexFormat.of().formatHex(mac.doFinal(payload));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 is not available", e);
        }
    }

    private long now() {
        return clock.instant().getEpochSecond();
    }
}
