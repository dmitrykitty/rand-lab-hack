package pl.eppka.crm.record;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/** Common part of records that belong to a client (contacts, cases, opportunities, orders, attachments). */
@MappedSuperclass
@Getter
@Setter
public abstract class ClientRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "klient_id")
    private Integer clientId;
}
