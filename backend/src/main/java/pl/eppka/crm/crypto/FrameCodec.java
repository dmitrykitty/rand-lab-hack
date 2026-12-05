package pl.eppka.crm.crypto;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Encrypted envelope of every /api request and response: {@code {"iv": Base64(nonce), "d": Base64(ciphertext||tag)}}.
 * AES-256-GCM with a 12-byte nonce, 16-byte tag and no associated data. The browser does the same with WebCrypto.
 */
public final class FrameCodec {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_LENGTH = 16;

    private final SecretKeySpec key;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public FrameCodec(byte[] key, ObjectMapper objectMapper) {
        if (key.length != 32) {
            throw new IllegalArgumentException("Frame key must be 32 bytes");
        }
        this.key = new SecretKeySpec(key, "AES");
        this.objectMapper = objectMapper;
    }

    /** Decrypts a request body and returns the plaintext bytes (JSON of the actual request). */
    public byte[] open(byte[] body) throws InvalidFrameException {
        JsonNode frame;
        try {
            frame = objectMapper.readTree(body);
        } catch (IOException e) {
            throw new InvalidFrameException("Frame is not JSON", e);
        }
        if (frame == null || !frame.isObject() || !frame.path("iv").isTextual() || !frame.path("d").isTextual()) {
            throw new InvalidFrameException("Frame must be an object with text fields iv and d");
        }
        byte[] nonce = StrictBase64.decode(frame.get("iv").asText())
                .orElseThrow(() -> new InvalidFrameException("iv is not Base64"));
        byte[] data = StrictBase64.decode(frame.get("d").asText())
                .orElseThrow(() -> new InvalidFrameException("d is not Base64"));
        if (nonce.length != NONCE_LENGTH || data.length < TAG_LENGTH) {
            throw new InvalidFrameException("Wrong nonce or ciphertext length");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH * 8, nonce));
            return cipher.doFinal(data);
        } catch (GeneralSecurityException e) {
            throw new InvalidFrameException("Frame authentication failed", e);
        }
    }

    /** Encrypts a response (plaintext JSON) into the JSON frame sent back to the browser. */
    public byte[] seal(byte[] plaintext) {
        byte[] nonce = new byte[NONCE_LENGTH];
        random.nextBytes(nonce);
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_LENGTH * 8, nonce));
            Map<String, String> frame = new LinkedHashMap<>();
            frame.put("iv", StrictBase64.encode(nonce));
            frame.put("d", StrictBase64.encode(cipher.doFinal(plaintext)));
            return objectMapper.writeValueAsBytes(frame);
        } catch (GeneralSecurityException | JsonProcessingException e) {
            throw new IllegalStateException("Cannot encrypt response frame", e);
        }
    }
}
