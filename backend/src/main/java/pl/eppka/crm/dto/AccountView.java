package pl.eppka.crm.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import pl.eppka.crm.entity.Account;

public record AccountView(
        String login,
        @JsonProperty("nazwa") String displayName,
        @JsonProperty("rola") String role,
        @JsonProperty("zakres") String scope) {

    public static AccountView from(Account account) {
        return new AccountView(account.getLogin(), account.getDisplayName(), account.getRole(), account.getScope());
    }
}
