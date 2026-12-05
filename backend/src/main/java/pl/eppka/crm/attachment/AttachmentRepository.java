package pl.eppka.crm.attachment;

import java.util.List;
import org.springframework.data.jpa.repository.Query;
import pl.eppka.crm.record.ClientRecordRepository;

public interface AttachmentRepository extends ClientRecordRepository<Attachment> {

    /** Attachment metadata without the file content (the list does not need the bytes). */
    @Query("select r.id as id, r.clientId as clientId, r.fileName as fileName, r.size as size, r.sha256 as sha256"
            + " from Attachment r where (:clientId is null or r.clientId = :clientId) and " + IN_SCOPE
            + " order by r.id")
    List<AttachmentSummary> findVisibleSummaries(Integer clientId, String scope);

    interface AttachmentSummary {
        Integer getId();

        Integer getClientId();

        String getFileName();

        Integer getSize();

        String getSha256();
    }
}
