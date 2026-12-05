package pl.eppka.crm.web;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import pl.eppka.crm.api.ApiException;
import pl.eppka.crm.api.ApiService;
import pl.eppka.crm.api.RequestPayload;
import pl.eppka.crm.config.CrmProperties;
import pl.eppka.crm.crypto.FrameCodec;
import pl.eppka.crm.crypto.InvalidFrameException;
import pl.eppka.crm.session.SessionCookies;

/**
 * The single RPC endpoint of the frontend: {@code POST /api} with an encrypted frame in, an encrypted frame out.
 * Transport problems (missing header, too large, not a valid frame) are plain-text HTTP errors; everything after
 * decryption is answered with HTTP 200 and a business status inside the frame.
 */
@RestController
class ApiController {

    private static final long MAX_BODY_BYTES = 40L * 1024 * 1024;

    private final FrameCodec frames;
    private final ApiService api;
    private final SessionCookies sessionCookies;
    private final ObjectMapper objectMapper;
    private final CrmProperties properties;

    ApiController(FrameCodec frames, ApiService api, SessionCookies sessionCookies, ObjectMapper objectMapper,
                  CrmProperties properties) {
        this.frames = frames;
        this.api = api;
        this.sessionCookies = sessionCookies;
        this.objectMapper = objectMapper;
        this.properties = properties;
    }

    @RequestMapping("/api")
    ResponseEntity<byte[]> api(HttpServletRequest request) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            return PlainText.notFound();
        }
        // CSRF guard: a cross-site form cannot set a custom header without a CORS preflight.
        if (request.getHeader("X-CRM") == null) {
            return PlainText.of(403, "Brak naglowka X-CRM");
        }
        RequestPayload payload;
        try {
            payload = decrypt(RequestBodies.read(request, MAX_BODY_BYTES));
        } catch (ApiException e) {
            return PlainText.of(e.code(), e.getMessage());
        } catch (InvalidFrameException e) {
            return PlainText.of(400, "Nieprawidlowa ramka");
        }

        boolean secureCookie = request.isSecure() || properties.secureCookie();
        ApiService.Result result = api.handle(payload, sessionCookies.read(request), secureCookie);

        byte[] frame = frames.seal(objectMapper.writeValueAsBytes(result.response()));
        return ResponseEntity.ok()
                .contentType(PlainText.JSON_UTF8)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.SET_COOKIE, result.setCookieHeaders().toArray(String[]::new))
                .body(frame);
    }

    private RequestPayload decrypt(byte[] body) throws InvalidFrameException {
        byte[] plaintext = frames.open(body);
        JsonNode json;
        try {
            json = objectMapper.readTree(plaintext);
        } catch (IOException e) {
            throw new InvalidFrameException("Decrypted request is not JSON", e);
        }
        if (!(json instanceof ObjectNode object)) {
            throw new InvalidFrameException("Decrypted request is not a JSON object");
        }
        return new RequestPayload(object);
    }
}
