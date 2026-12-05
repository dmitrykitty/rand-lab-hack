package pl.eppka.crm.account;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "konta")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Account {

    public static final String ADMIN = "admin";
    public static final String MANAGER = "kierownik";

    @Id
    private String login;

    @Column(name = "nazwa")
    private String displayName;

    @Column(name = "rola")
    private String role;

    /** null = sees all clients, otherwise only clients assigned to this scope in "zakresy". */
    @Column(name = "zakres")
    private String scope;

    @Column(name = "skrot_hasla")
    private String passwordHash;

    public boolean isAdmin() {
        return ADMIN.equals(role);
    }

    public boolean canDelete() {
        return isAdmin() || MANAGER.equals(role);
    }
}
