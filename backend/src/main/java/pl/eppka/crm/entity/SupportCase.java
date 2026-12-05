package pl.eppka.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "sprawy")
@Getter
@Setter
public class SupportCase extends ClientRecord {

    @Column(name = "tytul")
    private String title;

    @Column(name = "opis")
    private String description;

    private String status;

    @Column(name = "priorytet")
    private String priority;

    @Column(name = "termin")
    private LocalDate dueDate;
}
