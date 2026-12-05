package pl.eppka.crm.account;

import java.util.List;
import pl.eppka.crm.api.ApiOperation;
import pl.eppka.crm.api.ApiOperations;
import pl.eppka.crm.api.RequestPayload;
import pl.eppka.crm.api.Texts;

/** /api operations of the account administration screen ("konta*"). Admin only. */
@ApiOperations
class AccountOperations {

    private final AccountService accounts;

    AccountOperations(AccountService accounts) {
        this.accounts = accounts;
    }

    @ApiOperation("ja")
    AccountView currentAccount(Account caller, RequestPayload payload) {
        return AccountView.of(caller);
    }

    @ApiOperation(value = "konta", minimumRole = Role.ADMIN)
    List<AccountView> list(Account caller, RequestPayload payload) {
        return accounts.list(caller);
    }

    @ApiOperation(value = "kontoDodaj", minimumRole = Role.ADMIN, locksAccounts = true)
    Object create(Account caller, RequestPayload payload) {
        accounts.create(caller, new AccountService.NewAccount(
                Texts.strip(payload.text("login")),
                Texts.strip(payload.text("nazwa")),
                payload.text("rola"),
                payload.text("haslo"),
                Texts.strip(payload.text("zakres"))));
        return null;
    }

    @ApiOperation(value = "kontoZmien", minimumRole = Role.ADMIN, locksAccounts = true)
    Object update(Account caller, RequestPayload payload) {
        accounts.update(caller, new AccountService.AccountChange(
                Texts.strip(payload.text("login")),
                Texts.strip(payload.text("nazwa")),
                payload.text("rola"),
                payload.text("haslo")));
        return null;
    }

    @ApiOperation(value = "kontoUsun", minimumRole = Role.ADMIN, locksAccounts = true)
    Object delete(Account caller, RequestPayload payload) {
        accounts.delete(caller, Texts.strip(payload.text("login")));
        return null;
    }
}
