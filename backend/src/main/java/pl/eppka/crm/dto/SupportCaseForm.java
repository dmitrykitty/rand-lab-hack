package pl.eppka.crm.dto;

import static pl.eppka.crm.dto.RecordForm.parseDate;
import static pl.eppka.crm.dto.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.eppka.crm.entity.SupportCase;

public record SupportCaseForm(
        @JsonProperty("tytul")
        @NotBlank(message = "Pole tytul jest wymagane.")
        @Size(max = 160, message = "Pole tytul ma nieprawidłową długość lub zawartość.")
        String title,

        @JsonProperty("opis")
        @Size(max = 2000, message = "Pole opis ma nieprawidłową długość lub zawartość.")
        String description,

        @JsonProperty("status")
        @NotBlank(message = "Pole status jest wymagane.")
        @Pattern(regexp = "Nowa|W toku|Zamknięta", message = "Pole status ma nieprawidłową wartość.")
        String status,

        @JsonProperty("priorytet")
        @NotBlank(message = "Pole priorytet jest wymagane.")
        @Pattern(regexp = "Niski|Normalny|Wysoki", message = "Pole priorytet ma nieprawidłową wartość.")
        String priority,

        @JsonProperty("termin")
        @Pattern(regexp = DATE, message = "Pole termin musi być datą RRRR-MM-DD.")
        String dueDate) implements RecordForm<SupportCase> {

    public static SupportCaseForm from(SupportCase supportCase) {
        return new SupportCaseForm(text(supportCase.getTitle()), text(supportCase.getDescription()),
                text(supportCase.getStatus()), text(supportCase.getPriority()), text(supportCase.getDueDate()));
    }

    @Override
    public void applyTo(SupportCase supportCase) {
        supportCase.setTitle(title);
        supportCase.setDescription(description);
        supportCase.setStatus(status);
        supportCase.setPriority(priority);
        supportCase.setDueDate(parseDate("termin", dueDate));
    }
}
