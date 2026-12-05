package pl.eppka.crm.crypto;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The "USB key" from {@code klucz.bin}: 40 Ascii85 characters that decode to the 32-byte AES-256 key of /api frames.
 */
public final class UsbKey {

    private static final int ENCODED_LENGTH = 40;
    private static final int KEY_LENGTH = 32;

    private UsbKey() {
    }

    public static byte[] load(Path path) throws IOException {
        String text = Files.readString(path, StandardCharsets.US_ASCII).replaceAll("\\s+", "");
        if (text.length() != ENCODED_LENGTH) {
            throw new IllegalStateException("USB key must contain exactly 40 Ascii85 characters: " + path);
        }
        byte[] key = Ascii85.decode(text);
        if (key.length != KEY_LENGTH) {
            throw new IllegalStateException("USB key must decode to 32 bytes: " + path);
        }
        return key;
    }

    /** Ascii85 (btoa flavour, as Python's base64.a85decode): groups of 5 chars -> 4 bytes, 'z' = four zero bytes. */
    static final class Ascii85 {

        private Ascii85() {
        }

        static byte[] decode(String text) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            long group = 0;
            int count = 0;
            for (char c : text.toCharArray()) {
                if (c == 'z' && count == 0) {
                    out.writeBytes(new byte[4]);
                    continue;
                }
                if (c < '!' || c > 'u') {
                    throw new IllegalArgumentException("Invalid Ascii85 character: " + c);
                }
                group = group * 85 + (c - '!');
                if (++count == 5) {
                    writeGroup(out, group, 4);
                    group = 0;
                    count = 0;
                }
            }
            if (count > 0) {
                int padding = 5 - count;
                for (int i = 0; i < padding; i++) {
                    group = group * 85 + 84;
                }
                writeGroup(out, group, 4 - padding);
            }
            return out.toByteArray();
        }

        private static void writeGroup(ByteArrayOutputStream out, long group, int length) {
            if (group > 0xFFFFFFFFL) {
                throw new IllegalArgumentException("Ascii85 group out of range");
            }
            for (int i = 0; i < length; i++) {
                out.write((int) (group >>> (24 - 8 * i)) & 0xFF);
            }
        }
    }
}
