package pl.eppka.crm.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "klienci")
@Getter
@Setter
public class Client {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer id;

    @Column(name = "nazwa")
    private String name;

    private String nip;

    private String email;

    @Column(name = "telefon")
    private String phone;

    @Column(name = "miasto")
    private String city;

    @Column(name = "adres")
    private String address;

    private String status;

    @Column(name = "regulamin")
    private String regulations;

    @Column(name = "rodzaj")
    private String kind;
}
