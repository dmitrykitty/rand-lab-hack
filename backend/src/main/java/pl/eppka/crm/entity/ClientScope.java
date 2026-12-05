package pl.eppka.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Assignment of a client to an access scope. */
@Entity
@Table(name = "zakresy")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ClientScope {

    @Id
    @Column(name = "klient_id")
    private Integer clientId;

    @Column(name = "zakres")
    private String scope;
}
