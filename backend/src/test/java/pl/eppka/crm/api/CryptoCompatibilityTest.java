package pl.eppka.crm.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.web.server.ResponseStatusException;
import pl.eppka.crm.account.PasswordHasher;
import pl.eppka.crm.common.CrmProperties;

/** Test vectors were produced by the Python migration code (migracja/krypto.py); Java must read them unchanged. */
class CryptoCompatibilityTest {

    /** Ascii85 of bytes 0..31, the same format as klucz.bin. */
    private static final String TEST_KEY = "!!*-'\"9eu7#RLhG$k3[W&.oNg'GVB\"(`=52*$$(B";

    @Test
    void decryptsFrameEncryptedByPython(@TempDir Path dir) throws Exception {
        FrameCipher cipher = cipher(dir);
        String pythonFrame = "{\"iv\":\"li1pLzQuIbHqDvse\",\"d\":\"ud8FE8g7bwofDemTk7TgEQWdYsVF8foxA0aFQKs8xPDn1Ln4Org7t6veNPuxMD0E3mtbjfsPLKKPEFHTU0c2QLLLSAc=\"}";

        JsonNode request = cipher.decrypt(pythonFrame, JsonNode.class);

        assertThat(request.get("op").asText()).isEqualTo("lista");
        assertThat(request.get("x").asText()).isEqualTo("zażółć");
    }

    @Test
    void encryptedFrameDecryptsBack(@TempDir Path dir) throws Exception {
        FrameCipher cipher = cipher(dir);

        JsonNode response = cipher.decrypt(cipher.encrypt(java.util.Map.of("kod", 200)), JsonNode.class);

        assertThat(response.get("kod").asInt()).isEqualTo(200);
    }

    @Test
    void rejectsGarbage(@TempDir Path dir) throws Exception {
        FrameCipher cipher = cipher(dir);

        assertThatThrownBy(() -> cipher.decrypt("not json", JsonNode.class)).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(() -> cipher.decrypt("{\"iv\":\"AAAA\",\"d\":\"AAAA\"}", JsonNode.class))
                .isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void verifiesPasswordHashCreatedByPython() {
        PasswordHasher hasher = new PasswordHasher();
        String pythonHash = "pbkdf2-sha256$1000$Ak+GFU6P6k/r5VzZ0p/ChQ==$JemMEIrBXlY3sa3L1eQzup/EmHBBIaNB9CoPtK0JjgM=";

        assertThat(hasher.matches("correct horse battery", pythonHash)).isTrue();
        assertThat(hasher.matches("wrong password", pythonHash)).isFalse();
        assertThat(hasher.matches("x", "not-a-hash")).isFalse();
    }

    @Test
    void newHashesVerify() {
        PasswordHasher hasher = new PasswordHasher();
        String hash = hasher.hash("zażółć gęślą");

        assertThat(hasher.matches("zażółć gęślą", hash)).isTrue();
        assertThat(hasher.matches("zazolc gesla", hash)).isFalse();
    }

    private static FrameCipher cipher(Path dir) throws Exception {
        Path key = Files.writeString(dir.resolve("klucz.bin"), TEST_KEY);
        return new FrameCipher(new CrmProperties(key, null), new ObjectMapper());
    }
}
