package pl.eppka.crm.client;

import static pl.eppka.crm.record.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.eppka.crm.record.RecordForm;

public record ClientForm(
        @JsonProperty("nazwa")
        @NotBlank(message = "Pole nazwa jest wymagane.")
        @Size(max = 120, message = "Pole nazwa ma nieprawidłową długość lub zawartość.")
        String name,

        @JsonProperty("nip")
        @Size(max = 20, message = "Pole nip ma nieprawidłową długość lub zawartość.")
        String nip,

        @JsonProperty("email")
        @Size(max = 120, message = "Pole email ma nieprawidłową długość lub zawartość.")
        String email,

        @JsonProperty("telefon")
        @Size(max = 30, message = "Pole telefon ma nieprawidłową długość lub zawartość.")
        String phone,

        @JsonProperty("miasto")
        @Size(max = 60, message = "Pole miasto ma nieprawidłową długość lub zawartość.")
        String city,

        @JsonProperty("adres")
        @Size(max = 160, message = "Pole adres ma nieprawidłową długość lub zawartość.")
        String address,

        @JsonProperty("status")
        @NotBlank(message = "Pole status jest wymagane.")
        @Pattern(regexp = "Aktywny|Potencjalny|Nieaktywny", message = "Pole status ma nieprawidłową wartość.")
        String status,

        @JsonProperty("regulamin")
        @Size(max = 100_000, message = "Pole regulamin ma nieprawidłową długość lub zawartość.")
        String regulations,

        @JsonProperty("rodzaj")
        @NotBlank(message = "Pole rodzaj jest wymagane.")
        @Pattern(regexp = "Firma|Osoba prywatna", message = "Pole rodzaj ma nieprawidłową wartość.")
        String kind) implements RecordForm<Client> {

    public static ClientForm from(Client client) {
        return new ClientForm(text(client.getName()), text(client.getNip()), text(client.getEmail()),
                text(client.getPhone()), text(client.getCity()), text(client.getAddress()), text(client.getStatus()),
                text(client.getRegulations()), text(client.getKind()));
    }

    @Override
    public void applyTo(Client client) {
        client.setName(name);
        client.setNip(nip);
        client.setEmail(email);
        client.setPhone(phone);
        client.setCity(city);
        client.setAddress(address);
        client.setStatus(status);
        client.setRegulations(regulations);
        client.setKind(kind);
    }
}
