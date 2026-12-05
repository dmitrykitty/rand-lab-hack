package pl.eppka.crm.dto;

import static pl.eppka.crm.dto.RecordForm.parseAmount;
import static pl.eppka.crm.dto.RecordForm.parseDate;
import static pl.eppka.crm.dto.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.eppka.crm.entity.Opportunity;

public record OpportunityForm(
        @JsonProperty("nazwa")
        @NotBlank(message = "Pole nazwa jest wymagane.")
        @Size(max = 160, message = "Pole nazwa ma nieprawidłową długość lub zawartość.")
        String name,

        @JsonProperty("etap")
        @NotBlank(message = "Pole etap jest wymagane.")
        @Pattern(regexp = "Nowa|Kwalifikacja|Oferta|Negocjacje|Wygrana|Przegrana",
                message = "Pole etap ma nieprawidłową wartość.")
        String stage,

        @JsonProperty("wartosc")
        @NotBlank(message = "Pole wartosc jest wymagane.")
        @Size(max = 16, message = "Pole wartosc ma nieprawidłową długość lub zawartość.")
        @Pattern(regexp = AMOUNT, message = "Pole wartosc musi być kwotą.")
        @DecimalMax(value = MAX_AMOUNT, message = "Pole wartosc musi być kwotą.")
        String value,

        @JsonProperty("dataZamkniecia")
        @Pattern(regexp = DATE, message = "Pole dataZamkniecia musi być datą RRRR-MM-DD.")
        String closeDate) implements RecordForm<Opportunity> {

    public static OpportunityForm from(Opportunity opportunity) {
        return new OpportunityForm(text(opportunity.getName()), text(opportunity.getStage()),
                text(opportunity.getValue()), text(opportunity.getCloseDate()));
    }

    @Override
    public void applyTo(Opportunity opportunity) {
        opportunity.setName(name);
        opportunity.setStage(stage);
        opportunity.setValue(parseAmount(value));
        opportunity.setCloseDate(parseDate("dataZamkniecia", closeDate));
    }
}
