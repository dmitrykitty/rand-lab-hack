package pl.eppka.crm.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

/** Vectors were produced by the reference Python code (migracja/krypto.py); Java must read them unchanged. */
class CryptoCompatibilityTest {

    private static final byte[] TEST_KEY = new byte[32];

    static {
        for (int i = 0; i < 32; i++) {
            TEST_KEY[i] = (byte) i;
        }
    }

    private final FrameCodec frames = new FrameCodec(TEST_KEY, new ObjectMapper());

    @Test
    void opensFrameEncryptedByPython() throws Exception {
        String frame = "{\"iv\":\"li1pLzQuIbHqDvse\",\"d\":\"ud8FE8g7bwofDemTk7TgEQWdYsVF8foxA0aFQKs8xPDn1Ln4Org7t6veNPuxMD0E3mtbjfsPLKKPEFHTU0c2QLLLSAc=\"}";

        String plaintext = new String(frames.open(frame.getBytes(StandardCharsets.UTF_8)), StandardCharsets.UTF_8);

        assertThat(plaintext).isEqualTo("{\"op\": \"lista\", \"typ\": \"klienci\", \"x\": \"zażółć\"}");
    }

    @Test
    void sealedFrameRoundTrips() throws Exception {
        byte[] message = "{\"kod\":200}".getBytes(StandardCharsets.UTF_8);

        assertThat(frames.open(frames.seal(message))).isEqualTo(message);
    }

    @Test
    void rejectsTamperedOrMalformedFrames() {
        byte[] sealed = frames.seal("{}".getBytes(StandardCharsets.UTF_8));
        String tampered = new String(sealed, StandardCharsets.UTF_8).replaceFirst("\"d\":\"(.)", "\"d\":\"A");

        assertThatThrownBy(() -> frames.open("not json".getBytes())).isInstanceOf(InvalidFrameException.class);
        assertThatThrownBy(() -> frames.open("[1]".getBytes())).isInstanceOf(InvalidFrameException.class);
        assertThatThrownBy(() -> frames.open("{\"iv\":\"AAAA\",\"d\":\"AAAA\"}".getBytes()))
                .isInstanceOf(InvalidFrameException.class);
        assertThatThrownBy(() -> frames.open(tampered.getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(InvalidFrameException.class);
    }

    @Test
    void verifiesPasswordHashCreatedByPython() {
        PasswordHasher hasher = new PasswordHasher();
        String pythonHash = "pbkdf2-sha256$1000$Ak+GFU6P6k/r5VzZ0p/ChQ==$JemMEIrBXlY3sa3L1eQzup/EmHBBIaNB9CoPtK0JjgM=";

        assertThat(hasher.verify("correct horse battery", pythonHash)).isTrue();
        assertThat(hasher.verify("wrong password", pythonHash)).isFalse();
    }

    @Test
    void hashesAndVerifiesNewPasswords() {
        PasswordHasher hasher = new PasswordHasher();
        String hash = hasher.hash("zażółć gęślą");

        assertThat(hash).startsWith("pbkdf2-sha256$100000$");
        assertThat(hasher.verify("zażółć gęślą", hash)).isTrue();
        assertThat(hasher.verify("zazolc gesla", hash)).isFalse();
    }

    @Test
    void rejectsMalformedHashes() {
        PasswordHasher hasher = new PasswordHasher();

        assertThat(hasher.verify("x", "plain-text")).isFalse();
        assertThat(hasher.verify("x", "pbkdf2-sha256$abc$AAAA$AAAA")).isFalse();
        assertThat(hasher.verify("x", "pbkdf2-sha256$0$Ak+GFU6P6k/r5VzZ0p/ChQ==$JemMEIrBXlY3sa3L1eQzup/EmHBBIaNB9CoPtK0JjgM="))
                .isFalse();
        assertThat(hasher.verify("x", "md5$1000$Ak+GFU6P6k/r5VzZ0p/ChQ==$JemMEIrBXlY3sa3L1eQzup/EmHBBIaNB9CoPtK0JjgM="))
                .isFalse();
    }

    @Test
    void decodesAscii85LikePython() {
        byte[] decoded = UsbKey.Ascii85.decode("A7]@cBPD3sCi+'.E,fo>FEMbNG^4U^I!pHnJ:W<)");

        assertThat(decoded).isEqualTo(Base64.getDecoder().decode("ZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXp7fH1+f4CBgoM="));
    }

    @Test
    void strictBase64RequiresPadding() {
        assertThat(StrictBase64.decode("YWJjZA==")).isPresent();
        assertThat(StrictBase64.decode("YWJjZA")).isEmpty();
        assertThat(StrictBase64.decode("@@@@")).isEmpty();
    }
}
