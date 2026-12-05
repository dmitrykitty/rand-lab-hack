package pl.eppka.crm.dto;

import static pl.eppka.crm.dto.RecordForm.parseAmount;
import static pl.eppka.crm.dto.RecordForm.parseDate;
import static pl.eppka.crm.dto.RecordForm.text;

import com.fasterxml.jackson.annotation.JsonProperty;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import pl.eppka.crm.entity.SalesOrder;

public record SalesOrderForm(
        @JsonProperty("numer")
        @NotBlank(message = "Pole numer jest wymagane.")
        @Size(max = 30, message = "Pole numer ma nieprawidłową długość lub zawartość.")
        String number,

        @JsonProperty("data")
        @NotBlank(message = "Pole data jest wymagane.")
        @Pattern(regexp = DATE, message = "Pole data musi być datą RRRR-MM-DD.")
        String date,

        @JsonProperty("pozycje")
        @NotBlank(message = "Pole pozycje jest wymagane.")
        @Size(max = 2000, message = "Pole pozycje ma nieprawidłową długość lub zawartość.")
        String items,

        @JsonProperty("wartosc")
        @NotBlank(message = "Pole wartosc jest wymagane.")
        @Size(max = 16, message = "Pole wartosc ma nieprawidłową długość lub zawartość.")
        @Pattern(regexp = AMOUNT, message = "Pole wartosc musi być kwotą.")
        @DecimalMax(value = MAX_AMOUNT, message = "Pole wartosc musi być kwotą.")
        String value,

        @JsonProperty("status")
        @NotBlank(message = "Pole status jest wymagane.")
        @Pattern(regexp = "Nowe|W realizacji|Zrealizowane|Anulowane", message = "Pole status ma nieprawidłową wartość.")
        String status) implements RecordForm<SalesOrder> {

    public static SalesOrderForm from(SalesOrder order) {
        return new SalesOrderForm(text(order.getNumber()), text(order.getDate()), text(order.getItems()),
                text(order.getValue()), text(order.getStatus()));
    }

    @Override
    public void applyTo(SalesOrder order) {
        order.setNumber(number);
        order.setDate(parseDate("data", date));
        order.setItems(items);
        order.setValue(parseAmount(value));
        order.setStatus(status);
    }
}
