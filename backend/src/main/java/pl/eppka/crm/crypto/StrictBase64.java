package pl.eppka.crm.crypto;

import java.util.Base64;
import java.util.Optional;

/**
 * Standard Base64 that also requires correct padding. {@link Base64#getDecoder()} silently accepts missing padding,
 * the frontend always sends padded data, and the legacy implementation rejected unpadded input.
 */
public final class StrictBase64 {

    private StrictBase64() {
    }

    public static Optional<byte[]> decode(String text) {
        if (text == null || text.length() % 4 != 0) {
            return Optional.empty();
        }
        try {
            return Optional.of(Base64.getDecoder().decode(text));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public static String encode(byte[] data) {
        return Base64.getEncoder().encodeToString(data);
    }
}
