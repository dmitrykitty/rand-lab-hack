package pl.eppka.crm.config;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "crm")
public record CrmProperties(Path usbKey, Ollama ollama) {

    public record Ollama(String url, String model) {
    }
}
