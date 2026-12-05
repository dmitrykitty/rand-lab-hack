package pl.eppka.crm.api;

import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.account.AccountService;
import pl.eppka.crm.account.AccountView;
import pl.eppka.crm.account.AuthService;
import pl.eppka.crm.attachment.AttachmentService;
import pl.eppka.crm.common.BadRequestException;
import pl.eppka.crm.record.RecordService;

/**
 * Runs one operation of the frontend protocol ("op" in the decrypted request). Everything except login requires
 * a logged-in user. The returned object becomes "dane" of the response.
 */
@Service
@RequiredArgsConstructor
public class ApiService {

    private final AuthService authService;
    private final AccountService accountService;
    private final RecordService recordService;
    private final AttachmentService attachmentService;

    public Object execute(ApiRequest r, HttpServletRequest http) {
        if (r.operation().equals("logowanie")) {
            return AccountView.from(authService.login(r.login(), r.password(), http));
        }
        Account user = authService.currentUser(http);
        return switch (r.operation()) {
            case "ja" -> AccountView.from(user);
            case "wyloguj" -> {
                authService.logout(http);
                yield null;
            }
            case "lista" -> recordService.list(r.type(), r.clientId(), user);
            case "jeden" -> recordService.get(r.type(), r.id(), user);
            case "dodaj" -> recordService.create(r.type(), r.data(), r.clientId(), user);
            case "zmien" -> recordService.update(r.type(), r.id(), r.data(), r.clientId(), user);
            case "usun" -> {
                recordService.delete(r.type(), r.id(), user);
                yield null;
            }
            case "zalacznikDodaj" -> attachmentService.upload(r.clientId(), r.name(), r.content(), user);
            case "zalacznikPobierz" -> attachmentService.download(r.clientId(), r.id(), user);
            case "konta" -> accountService.list(user);
            case "kontoDodaj" -> {
                accountService.create(user, r.login(), r.name(), r.role(), r.password(), r.scope());
                yield null;
            }
            case "kontoZmien" -> {
                accountService.update(user, r.login(), r.name(), r.role(), r.password());
                yield null;
            }
            case "kontoUsun" -> {
                accountService.delete(user, r.login());
                yield null;
            }
            default -> throw new BadRequestException("Nieznana operacja.");
        };
    }
}
