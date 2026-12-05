package pl.eppka.crm.rag;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Which version (SHA-256 of the text) of a client's regulation is currently indexed. */
@Entity
@Table(name = "regulation_index_state")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RegulationIndexState {

    @Id
    private Integer clientId;

    private String textHash;

    private Instant indexedAt;
}
