package pl.eppka.crm.service;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.eppka.crm.dto.AttachmentFields;
import pl.eppka.crm.dto.AttachmentFile;
import pl.eppka.crm.dto.IdResponse;
import pl.eppka.crm.dto.RecordView;
import pl.eppka.crm.entity.Account;
import pl.eppka.crm.entity.Attachment;
import pl.eppka.crm.exception.BadRequestException;
import pl.eppka.crm.exception.CrmException;
import pl.eppka.crm.exception.NotFoundException;
import pl.eppka.crm.repository.AttachmentRepository;

/** Client files stored in PostgreSQL; every download re-checks the SHA-256 recorded at import or upload. */
@Service
@RequiredArgsConstructor
public class AttachmentService {

    private static final int MAX_FILE_SIZE = 20 * 1024 * 1024;

    private final AttachmentRepository attachments;
    private final ClientService clients;

    public List<RecordView> list(Integer clientId, Account user) {
        return attachments.findVisibleSummaries(clientId, user.getScope()).stream()
                .map(a -> new RecordView(a.getId(), a.getClientId(), AttachmentFields.from(a)))
                .toList();
    }

    @Transactional
    public IdResponse upload(Integer clientId, String name, String base64Content, Account user) {
        String path = name.replace('\\', '/');
        String fileName = path.substring(path.lastIndexOf('/') + 1);
        byte[] content = decodeBase64(base64Content);
        if (content.length == 0 || fileName.isEmpty() || fileName.contains("\0")) {
            throw new BadRequestException("Nie wybrano pliku albo plik jest pusty.");
        }
        if (content.length > MAX_FILE_SIZE) {
            throw new BadRequestException("Plik jest za duży (maksymalnie 20 MB).");
        }
        if (!clients.isVisible(clientId, user)) {
            throw new NotFoundException();
        }
        Attachment attachment = new Attachment();
        attachment.setClientId(clientId);
        attachment.setFileName(fileName);
        attachment.setSize(content.length);
        attachment.setSha256(sha256(content));
        attachment.setContent(content);
        return new IdResponse(attachments.save(attachment).getId());
    }

    public AttachmentFile download(Integer clientId, Integer id, Account user) {
        Attachment attachment = attachments.findVisibleById(id, user.getScope())
                .filter(a -> a.getClientId().equals(clientId))
                .orElseThrow(NotFoundException::new);
        if (attachment.getSha256() != null && !attachment.getSha256().equals(sha256(attachment.getContent()))) {
            throw new CrmException(HttpStatus.BAD_GATEWAY, "Odszyfrowany plik nie zgadza się z sumą kontrolną.");
        }
        String fileName = attachment.getFileName() == null || attachment.getFileName().isEmpty()
                ? "zalacznik-" + id : attachment.getFileName();
        return new AttachmentFile(fileName, Base64.getEncoder().encodeToString(attachment.getContent()));
    }

    private static byte[] decodeBase64(String text) {
        String compact = text.replaceAll("\\s", "");
        try {
            if (compact.length() % 4 != 0) {
                throw new IllegalArgumentException("missing padding");
            }
            return Base64.getDecoder().decode(compact);
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Nieprawidłowa treść pliku.");
        }
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
