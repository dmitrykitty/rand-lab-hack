package pl.eppka.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "zamowienia")
@Getter
@Setter
public class SalesOrder extends ClientRecord {

    @Column(name = "numer")
    private String number;

    @Column(name = "data")
    private LocalDate date;

    @Column(name = "pozycje")
    private String items;

    @Column(name = "wartosc")
    private BigDecimal value;

    private String status;
}
