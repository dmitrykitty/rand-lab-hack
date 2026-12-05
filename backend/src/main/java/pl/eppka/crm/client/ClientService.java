package pl.eppka.crm.client;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.eppka.crm.account.Account;
import pl.eppka.crm.common.NotFoundException;
import pl.eppka.crm.record.FormValidator;
import pl.eppka.crm.record.IdResponse;
import pl.eppka.crm.record.RecordView;

@Service
@RequiredArgsConstructor
public class ClientService {

    private final ClientRepository clients;
    private final ClientScopeRepository scopes;
    private final FormValidator formValidator;
    private final ApplicationEventPublisher events;

    public List<RecordView> list(Account user) {
        return clients.findVisible(user.getScope()).stream().map(ClientService::view).toList();
    }

    public RecordView get(Integer id, Account user) {
        return view(find(id, user));
    }

    @Transactional
    public IdResponse create(JsonNode data, Account user) {
        ClientForm form = formValidator.read(data, ClientForm.class);
        Client client = new Client();
        form.applyTo(client);
        clients.save(client);
        if (user.getScope() != null) {
            // a client created by a scoped user must stay visible to that user
            scopes.save(new ClientScope(client.getId(), user.getScope()));
        }
        events.publishEvent(new RegulationChangedEvent(client.getId()));
        return new IdResponse(client.getId());
    }

    @Transactional
    public IdResponse update(Integer id, JsonNode data, Account user) {
        ClientForm form = formValidator.read(data, ClientForm.class);
        Client client = find(id, user);
        form.applyTo(client);
        events.publishEvent(new RegulationChangedEvent(client.getId()));
        return new IdResponse(client.getId());
    }

    /** Fails with DataIntegrityViolationException (reported as 400) while the client still has related records. */
    @Transactional
    public void delete(Integer id, Account user) {
        Client client = find(id, user);
        scopes.deleteById(client.getId());
        clients.delete(client);
        clients.flush();
    }

    public boolean isVisible(Integer clientId, Account user) {
        return clientId != null && clients.findVisibleById(clientId, user.getScope()).isPresent();
    }

    private Client find(Integer id, Account user) {
        if (id == null) {
            throw new NotFoundException();
        }
        return clients.findVisibleById(id, user.getScope()).orElseThrow(NotFoundException::new);
    }

    private static RecordView view(Client client) {
        return new RecordView(client.getId(), null, ClientForm.from(client));
    }
}
