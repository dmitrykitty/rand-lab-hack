package pl.eppka.crm.common;

import java.nio.file.Path;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** @param usbKey path to klucz.bin, the key that encrypts /api frames */
@ConfigurationProperties(prefix = "crm")
public record CrmProperties(Path usbKey) {
}
