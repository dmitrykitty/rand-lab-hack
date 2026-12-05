package pl.eppka.crm.web;

import java.nio.charset.StandardCharsets;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

/** Small plain-text responses for transport-level errors (no encrypted frame). */
public final class PlainText {

    public static final MediaType TEXT_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);
    public static final MediaType HTML_UTF8 = new MediaType("text", "html", StandardCharsets.UTF_8);
    public static final MediaType JSON_UTF8 = new MediaType("application", "json", StandardCharsets.UTF_8);

    private PlainText() {
    }

    public static ResponseEntity<byte[]> of(int status, String text) {
        return ResponseEntity.status(status)
                .contentType(TEXT_UTF8)
                .cacheControl(CacheControl.noStore())
                .body(text.getBytes(StandardCharsets.UTF_8));
    }

    public static ResponseEntity<byte[]> notFound() {
        return of(404, "Nie znaleziono.");
    }
}
