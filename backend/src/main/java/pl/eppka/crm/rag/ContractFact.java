package pl.eppka.crm.rag;

import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** A numeric contract parameter stated in a regulation sentence (e.g. complaint deadline = 14 days). */
@Entity
@Table(name = "contract_fact")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ContractFact {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    private Integer clientId;

    @Enumerated(EnumType.STRING)
    private ContractParameter parameter;

    private Integer value;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sentence_id")
    private RegulationSentence sentence;
}
