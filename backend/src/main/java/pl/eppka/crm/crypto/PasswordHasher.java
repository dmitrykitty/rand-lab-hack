package pl.eppka.crm.crypto;

import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Optional;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Password hashes in the format kept from the legacy database:
 * {@code pbkdf2-sha256$<iterations>$<Base64 salt, 16 B>$<Base64 hash, 32 B>} (PBKDF2-HMAC-SHA256, UTF-8 password).
 * Hashes migrated from Firebird are verified as they are, nothing is cracked or re-hashed.
 */
public final class PasswordHasher {

    private static final String SCHEME = "pbkdf2-sha256";
    private static final String ALGORITHM = "PBKDF2WithHmacSHA256";
    private static final int DEFAULT_ITERATIONS = 100_000;
    private static final int SALT_LENGTH = 16;
    private static final int HASH_LENGTH = 32;

    private final SecureRandom random = new SecureRandom();

    public String hash(String password) {
        byte[] salt = new byte[SALT_LENGTH];
        random.nextBytes(salt);
        byte[] hash = derive(password, salt, DEFAULT_ITERATIONS);
        return String.join("$", SCHEME, Integer.toString(DEFAULT_ITERATIONS),
                StrictBase64.encode(salt), StrictBase64.encode(hash));
    }

    public boolean verify(String password, String encoded) {
        String[] parts = encoded.split("\\$", -1);
        if (parts.length != 4 || !SCHEME.equals(parts[0])) {
            return false;
        }
        int iterations;
        try {
            iterations = Integer.parseInt(parts[1]);
        } catch (NumberFormatException e) {
            return false;
        }
        Optional<byte[]> salt = StrictBase64.decode(parts[2]);
        Optional<byte[]> expected = StrictBase64.decode(parts[3]);
        if (iterations <= 0 || salt.isEmpty() || expected.isEmpty()
                || salt.get().length != SALT_LENGTH || expected.get().length != HASH_LENGTH) {
            return false;
        }
        return MessageDigest.isEqual(derive(password, salt.get(), iterations), expected.get());
    }

    /** Spends the same time as a real check, so a missing login cannot be told apart from a wrong password. */
    public void simulateVerification(String password) {
        derive(password, new byte[SALT_LENGTH], DEFAULT_ITERATIONS);
    }

    private static byte[] derive(String password, byte[] salt, int iterations) {
        PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, iterations, HASH_LENGTH * 8);
        try {
            return SecretKeyFactory.getInstance(ALGORITHM).generateSecret(spec).getEncoded();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2-HMAC-SHA256 is not available", e);
        } finally {
            spec.clearPassword();
        }
    }
}
