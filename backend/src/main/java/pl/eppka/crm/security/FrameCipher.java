package pl.eppka.crm.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import pl.eppka.crm.config.CrmProperties;

/**
 * Every /api request and response is a frame {"iv": Base64(nonce), "d": Base64(ciphertext + tag)}, encrypted with
 * AES-256-GCM using the key from klucz.bin. The browser does the same with WebCrypto.
 */
@Component
public class FrameCipher {

    private static final String AES_GCM = "AES/GCM/NoPadding";
    private static final int NONCE_LENGTH = 12;
    private static final int TAG_BITS = 128;

    private final SecretKeySpec key;
    private final ObjectMapper objectMapper;
    private final SecureRandom random = new SecureRandom();

    public FrameCipher(CrmProperties properties, ObjectMapper objectMapper) throws IOException {
        String ascii85 = Files.readString(properties.usbKey()).replaceAll("\\s", "");
        this.key = new SecretKeySpec(decodeAscii85(ascii85), "AES");
        this.objectMapper = objectMapper;
    }

    public <T> T decrypt(String body, Class<T> type) {
        try {
            Frame frame = objectMapper.readValue(body, Frame.class);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, Base64.getDecoder().decode(frame.iv())));
            return objectMapper.readValue(cipher.doFinal(Base64.getDecoder().decode(frame.d())), type);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Nieprawidlowa ramka");
        }
    }

    public String encrypt(Object value) {
        try {
            byte[] nonce = new byte[NONCE_LENGTH];
            random.nextBytes(nonce);
            Cipher cipher = Cipher.getInstance(AES_GCM);
            cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, nonce));
            byte[] data = cipher.doFinal(objectMapper.writeValueAsBytes(value));
            Base64.Encoder base64 = Base64.getEncoder();
            return objectMapper.writeValueAsString(new Frame(base64.encodeToString(nonce), base64.encodeToString(data)));
        } catch (IOException | GeneralSecurityException e) {
            throw new IllegalStateException("Cannot encrypt response", e);
        }
    }

    record Frame(String iv, String d) {
    }

    /** Ascii85: every 5 characters encode 4 bytes (40 characters = 32-byte key). */
    private static byte[] decodeAscii85(String text) {
        ByteBuffer bytes = ByteBuffer.allocate(text.length() / 5 * 4);
        for (int i = 0; i + 5 <= text.length(); i += 5) {
            long group = 0;
            for (int j = 0; j < 5; j++) {
                group = group * 85 + (text.charAt(i + j) - '!');
            }
            bytes.putInt((int) group);
        }
        return bytes.array();
    }
}
