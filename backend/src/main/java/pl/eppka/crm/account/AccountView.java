package pl.eppka.crm.account;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/** Public part of an account as the frontend expects it (never contains the password hash). */
@JsonPropertyOrder({"login", "nazwa", "rola", "zakres"})
public record AccountView(
        @JsonProperty("login") String login,
        @JsonProperty("nazwa") String displayName,
        @JsonProperty("rola") String role,
        @JsonProperty("zakres") String scope) {

    public static AccountView of(Account account) {
        return new AccountView(account.login(), account.displayName(), account.roleName(), account.scope());
    }
}
