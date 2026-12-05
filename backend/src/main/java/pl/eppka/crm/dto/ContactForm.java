package pl.eppka.crm.dto;

import static pl.eppka.crm.dto.RecordForm.parseDate;
import static pl.eppka.crm.dto.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.eppka.crm.entity.Contact;

public record ContactForm(
        @JsonProperty("data")
        @NotBlank(message = "Pole data jest wymagane.")
        @Pattern(regexp = DATE, message = "Pole data musi być datą RRRR-MM-DD.")
        String date,

        @JsonProperty("rodzaj")
        @NotBlank(message = "Pole rodzaj jest wymagane.")
        @Pattern(regexp = "Telefon|Spotkanie|E-mail|Notatka", message = "Pole rodzaj ma nieprawidłową wartość.")
        String kind,

        @JsonProperty("temat")
        @NotBlank(message = "Pole temat jest wymagane.")
        @Size(max = 160, message = "Pole temat ma nieprawidłową długość lub zawartość.")
        String subject,

        @JsonProperty("tresc")
        @Size(max = 2000, message = "Pole tresc ma nieprawidłową długość lub zawartość.")
        String content) implements RecordForm<Contact> {

    public static ContactForm from(Contact contact) {
        return new ContactForm(text(contact.getDate()), text(contact.getKind()), text(contact.getSubject()),
                text(contact.getContent()));
    }

    @Override
    public void applyTo(Contact contact) {
        contact.setDate(parseDate("data", date));
        contact.setKind(kind);
        contact.setSubject(subject);
        contact.setContent(content);
    }
}
