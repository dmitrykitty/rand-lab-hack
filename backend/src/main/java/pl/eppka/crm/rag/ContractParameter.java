package pl.eppka.crm.rag;

import java.util.regex.Pattern;
import lombok.Getter;

/**
 * Numeric parameters that regulations state in fixed sentence templates. Every regulation repeats most of them
 * several times with different values, so all occurrences are kept and shown together.
 * {@code questionPattern} recognises a question about the parameter (lower case; the first matching one wins,
 * so more specific parameters come first).
 */
@Getter
public enum ContractParameter {

    CHANGE_NOTICE_DAYS("Wejście w życie zmian regulaminu", "dni",
            "wchodzą w życie po (\\d+) dniach", "zmian\\w* regulamin"),
    COMPLAINT_REVIEW_DAYS("Czas rozpatrzenia reklamacji", "dni",
            "rozpatrzenie trwa do (\\d+) dni", "rozpatr"),
    COMPLAINT_DEADLINE_DAYS("Termin zgłoszenia reklamacji", "dni",
            "Reklamację składa się na piśmie w ciągu (\\d+) dni", "reklamac"),
    NOTICE_PERIOD_MONTHS("Okres wypowiedzenia umowy", "mies.",
            "z zachowaniem (\\d+)-miesięcznego okresu wypowiedzenia", "wypowiedz|rozwiąz|zerwa"),
    RESPONSE_TIME_HOURS("Czas reakcji na zgłoszenie", "godz. roboczych",
            "Czas reakcji na zgłoszenie wynosi do (\\d+) godzin", "reakcj|reaguj|awari|usterk"),
    // before PAYMENT_TERM_DAYS: "Ile procent zniżki za płatność z góry?" asks about the discount
    DISCOUNT_PERCENT("Rabat za opłacenie z góry", "%",
            "Rabat w wysokości (\\d+)%", "rabat|zniżk|upust"),
    PAYMENT_TERM_DAYS("Termin płatności faktury", "dni",
            "w terminie (\\d+) dni od doręczenia", "płatnoś|zapłat|faktur|płaci"),
    LIABILITY_CAP_MONTHS("Limit odpowiedzialności Wykonawcy", "mies. wynagrodzenia",
            "za ostatnie (\\d+) miesi", "odpowiedzialnoś|odpowiada|odszkodow");

    private final String label;
    private final String unit;
    private final Pattern pattern;
    private final Pattern questionPattern;

    ContractParameter(String label, String unit, String regex, String questionRegex) {
        this.label = label;
        this.unit = unit;
        this.pattern = Pattern.compile(regex);
        this.questionPattern = Pattern.compile(questionRegex);
    }
}
