package pl.eppka.crm.config;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Runtime configuration, bound from {@code crm.*} in application.yml (which maps the environment variables). */
@ConfigurationProperties(prefix = "crm")
public record CrmProperties(
        Path usbKey,
        String sessionKey,
        boolean secureCookie,
        Duration sessionTtl,
        Ollama ollama) {

    public record Ollama(URI url, String model, Duration timeout) {
    }
}
