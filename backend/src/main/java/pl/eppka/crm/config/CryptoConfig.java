package pl.eppka.crm.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Clock;
import java.util.HexFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import pl.eppka.crm.crypto.FrameCodec;
import pl.eppka.crm.crypto.PasswordHasher;
import pl.eppka.crm.crypto.UsbKey;
import pl.eppka.crm.session.SessionTokens;

/** Wires the key material: the USB key for /api frames and the HMAC key for session cookies. */
@Configuration
class CryptoConfig {

    private static final Logger log = LoggerFactory.getLogger(CryptoConfig.class);
    private static final int MIN_SESSION_KEY_BYTES = 32;

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    FrameCodec frameCodec(CrmProperties properties, ObjectMapper objectMapper) throws IOException {
        return new FrameCodec(UsbKey.load(properties.usbKey()), objectMapper);
    }

    @Bean
    PasswordHasher passwordHasher() {
        return new PasswordHasher();
    }

    @Bean
    SessionTokens sessionTokens(CrmProperties properties, ObjectMapper objectMapper, Clock clock) {
        return new SessionTokens(sessionKey(properties.sessionKey()), properties.sessionTtl(), objectMapper, clock);
    }

    static byte[] sessionKey(String hex) {
        if (hex == null || hex.isBlank()) {
            log.warn("CRM_SESSION_KEY is not set: using a random key, sessions will not survive a restart.");
            byte[] key = new byte[MIN_SESSION_KEY_BYTES];
            new SecureRandom().nextBytes(key);
            return key;
        }
        byte[] key = HexFormat.of().parseHex(hex.strip());
        if (key.length < MIN_SESSION_KEY_BYTES) {
            throw new IllegalStateException("CRM_SESSION_KEY must hold at least 32 bytes (64 hex characters).");
        }
        return key;
    }
}
