package pl.eppka.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "kontakty")
@Getter
@Setter
public class Contact extends ClientRecord {

    @Column(name = "data")
    private LocalDate date;

    @Column(name = "rodzaj")
    private String kind;

    @Column(name = "temat")
    private String subject;

    @Column(name = "tresc")
    private String content;
}
