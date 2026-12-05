package pl.eppka.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "szanse")
@Getter
@Setter
public class Opportunity extends ClientRecord {

    @Column(name = "nazwa")
    private String name;

    @Column(name = "etap")
    private String stage;

    @Column(name = "wartosc")
    private BigDecimal value;

    @Column(name = "data_zamkniecia")
    private LocalDate closeDate;
}
