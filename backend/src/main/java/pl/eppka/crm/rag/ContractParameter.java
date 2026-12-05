package pl.eppka.crm.rag;

import java.util.regex.Pattern;
import lombok.Getter;

/**
 * Numeric parameters that regulations state in fixed sentence templates. Every regulation repeats most of them
 * several times with different values, so all occurrences are kept and shown together.
 */
@Getter
public enum ContractParameter {

    DISCOUNT_PERCENT("Rabat za opłacenie z góry", "%", "Rabat w wysokości (\\d+)%"),
    COMPLAINT_DEADLINE_DAYS("Termin zgłoszenia reklamacji", "dni", "Reklamację składa się na piśmie w ciągu (\\d+) dni"),
    COMPLAINT_REVIEW_DAYS("Czas rozpatrzenia reklamacji", "dni", "rozpatrzenie trwa do (\\d+) dni"),
    RESPONSE_TIME_HOURS("Czas reakcji na zgłoszenie", "godz. roboczych", "Czas reakcji na zgłoszenie wynosi do (\\d+) godzin"),
    LIABILITY_CAP_MONTHS("Limit odpowiedzialności Wykonawcy", "mies. wynagrodzenia", "za ostatnie (\\d+) miesi"),
    NOTICE_PERIOD_MONTHS("Okres wypowiedzenia umowy", "mies.", "z zachowaniem (\\d+)-miesięcznego okresu wypowiedzenia"),
    PAYMENT_TERM_DAYS("Termin płatności faktury", "dni", "w terminie (\\d+) dni od doręczenia"),
    CHANGE_NOTICE_DAYS("Wejście w życie zmian regulaminu", "dni", "wchodzą w życie po (\\d+) dniach");

    private final String label;
    private final String unit;
    private final Pattern pattern;

    ContractParameter(String label, String unit, String regex) {
        this.label = label;
        this.unit = unit;
        this.pattern = Pattern.compile(regex);
    }
}
