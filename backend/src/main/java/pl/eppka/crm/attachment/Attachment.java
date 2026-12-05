package pl.eppka.crm.attachment;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;
import pl.eppka.crm.record.ClientRecord;

@Entity
@Table(name = "zalaczniki")
@Getter
@Setter
public class Attachment extends ClientRecord {

    @Column(name = "nazwa_pliku")
    private String fileName;

    @Column(name = "rozmiar")
    private Integer size;

    private String sha256;

    @Column(name = "tresc")
    private byte[] content;
}
