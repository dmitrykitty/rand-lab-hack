package pl.eppka.crm.attachment;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.stereotype.Service;
import pl.eppka.crm.api.ApiException;
import pl.eppka.crm.attachment.AttachmentRepository.StoredFile;
import pl.eppka.crm.crypto.StrictBase64;
import pl.eppka.crm.api.Texts;
import pl.eppka.crm.record.AccessScope;
import pl.eppka.crm.record.CreatedId;
import pl.eppka.crm.record.RecordService;

/**
 * Upload and download of client files. Every download re-checks the SHA-256 recorded at import/upload time,
 * so a corrupted file is reported (502) instead of being silently served.
 */
@Service
public class AttachmentService {

    private static final int MAX_FILE_SIZE = 20 * 1024 * 1024;

    private final AttachmentRepository attachments;
    private final RecordService records;

    public AttachmentService(AttachmentRepository attachments, RecordService records) {
        this.attachments = attachments;
        this.records = records;
    }

    public CreatedId upload(AccessScope scope, Integer clientId, String originalName, String base64Content) {
        String fileName = baseName(originalName);
        byte[] content = StrictBase64.decode(Texts.removeSpaces(base64Content))
                .orElseThrow(() -> ApiException.badRequest("Nieprawidłowa treść pliku."));
        if (content.length == 0 || fileName.isEmpty() || Texts.containsNul(fileName)) {
            throw ApiException.badRequest("Nie wybrano pliku albo plik jest pusty.");
        }
        if (content.length > MAX_FILE_SIZE) {
            throw ApiException.badRequest("Plik jest za duży (maksymalnie 20 MB).");
        }
        if (!records.isClientVisible(clientId, scope)) {
            throw ApiException.notFound();
        }
        return new CreatedId(attachments.insert(clientId, fileName, content, sha256(content)));
    }

    public AttachmentContent download(AccessScope scope, Integer clientId, Integer id) {
        if (id == null || clientId == null) {
            throw ApiException.notFound();
        }
        StoredFile file = attachments.find(id, clientId, scope).orElseThrow(ApiException::notFound);
        if (file.sha256() != null && !file.sha256().equals(sha256(file.content()))) {
            throw new ApiException(502, "Odszyfrowany plik nie zgadza się z sumą kontrolną.");
        }
        String name = file.fileName() == null || file.fileName().isEmpty() ? "zalacznik-" + id : file.fileName();
        return new AttachmentContent(name, StrictBase64.encode(file.content()));
    }

    /** Browsers may send a full path ("C:\dir\file.txt"); only the last segment is kept. */
    private static String baseName(String name) {
        String normalized = name.replace('\\', '/');
        return normalized.substring(normalized.lastIndexOf('/') + 1);
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
