package pl.eppka.crm.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pl.eppka.crm.dto.ContactForm;
import pl.eppka.crm.dto.IdResponse;
import pl.eppka.crm.dto.OpportunityForm;
import pl.eppka.crm.dto.RecordForm;
import pl.eppka.crm.dto.RecordView;
import pl.eppka.crm.dto.SalesOrderForm;
import pl.eppka.crm.dto.SupportCaseForm;
import pl.eppka.crm.entity.Account;
import pl.eppka.crm.entity.ClientRecord;
import pl.eppka.crm.entity.Contact;
import pl.eppka.crm.entity.Opportunity;
import pl.eppka.crm.entity.SalesOrder;
import pl.eppka.crm.entity.SupportCase;
import pl.eppka.crm.exception.BadRequestException;
import pl.eppka.crm.exception.ForbiddenException;
import pl.eppka.crm.exception.NotFoundException;
import pl.eppka.crm.repository.ClientRecordRepository;
import pl.eppka.crm.repository.ContactRepository;
import pl.eppka.crm.repository.OpportunityRepository;
import pl.eppka.crm.repository.SalesOrderRepository;
import pl.eppka.crm.repository.SupportCaseRepository;

/**
 * Generic record operations of the frontend ("typ" = klienci, kontakty, sprawy, szanse, zamowienia, zalaczniki).
 * Clients and attachments have their own services; the other types share the same CRUD below.
 * Everything is limited to clients visible in the user's scope.
 */
@Service
public class RecordService {

    private static final String CLIENTS = "klienci";
    private static final String ATTACHMENTS = "zalaczniki";

    private final ClientService clientService;
    private final AttachmentService attachmentService;
    private final FormValidator formValidator;
    private final Map<String, ChildType<?, ?>> childTypes;

    public RecordService(ClientService clientService, AttachmentService attachmentService, FormValidator formValidator,
                         ContactRepository contacts, SupportCaseRepository cases,
                         OpportunityRepository opportunities, SalesOrderRepository orders) {
        this.clientService = clientService;
        this.attachmentService = attachmentService;
        this.formValidator = formValidator;
        this.childTypes = Map.of(
                "kontakty", new ChildType<>(contacts, ContactForm.class, Contact::new, ContactForm::from),
                "sprawy", new ChildType<>(cases, SupportCaseForm.class, SupportCase::new, SupportCaseForm::from),
                "szanse", new ChildType<>(opportunities, OpportunityForm.class, Opportunity::new, OpportunityForm::from),
                "zamowienia", new ChildType<>(orders, SalesOrderForm.class, SalesOrder::new, SalesOrderForm::from));
    }

    public List<RecordView> list(String type, Integer clientId, Account user) {
        return switch (type) {
            case CLIENTS -> clientService.list(user);
            case ATTACHMENTS -> attachmentService.list(clientId, user);
            default -> childType(type).list(clientId, user.getScope());
        };
    }

    public RecordView get(String type, Integer id, Account user) {
        if (CLIENTS.equals(type)) {
            return clientService.get(id, user);
        }
        ChildType<?, ?> childType = childTypes.get(type);
        if (childType == null) {
            throw new NotFoundException();
        }
        return childType.get(id, user.getScope());
    }

    @Transactional
    public IdResponse create(String type, JsonNode data, Integer clientId, Account user) {
        if (CLIENTS.equals(type)) {
            return clientService.create(data, user);
        }
        return save(childType(type), true, null, data, clientId, user);
    }

    @Transactional
    public IdResponse update(String type, Integer id, JsonNode data, Integer clientId, Account user) {
        if (CLIENTS.equals(type)) {
            return clientService.update(id, data, user);
        }
        return save(childType(type), false, id, data, clientId, user);
    }

    @Transactional
    public void delete(String type, Integer id, Account user) {
        if (!user.canDelete()) {
            throw new ForbiddenException();
        }
        if (CLIENTS.equals(type)) {
            clientService.delete(id, user);
            return;
        }
        childType(type).delete(id, user.getScope());
    }

    /** Creates or updates a child record after validating the form and the client it belongs to. */
    private <E extends ClientRecord, F extends Record & RecordForm<E>> IdResponse save(
            ChildType<E, F> childType, boolean create, Integer id, JsonNode data, Integer clientId, Account user) {
        F form = formValidator.read(data, childType.formType());
        if (!clientService.isVisible(clientId, user)) {
            throw new BadRequestException("Wybrany klient nie istnieje.");
        }
        E record = create ? childType.newRecord().get() : childType.find(id, user.getScope());
        form.applyTo(record);
        record.setClientId(clientId);
        return new IdResponse(childType.repository().save(record).getId());
    }

    private ChildType<?, ?> childType(String type) {
        ChildType<?, ?> childType = childTypes.get(type);
        if (childType == null) {
            throw new NotFoundException("Nieznany typ.");
        }
        return childType;
    }

    /** What differs between child record types: repository, form and how to create/convert the entity. */
    private record ChildType<E extends ClientRecord, F extends Record & RecordForm<E>>(
            ClientRecordRepository<E> repository, Class<F> formType, Supplier<E> newRecord, Function<E, F> toForm) {

        List<RecordView> list(Integer clientId, String scope) {
            return repository.findVisible(clientId, scope).stream().map(this::view).toList();
        }

        RecordView get(Integer id, String scope) {
            return view(find(id, scope));
        }

        void delete(Integer id, String scope) {
            repository.delete(find(id, scope));
        }

        E find(Integer id, String scope) {
            if (id == null) {
                throw new NotFoundException();
            }
            return repository.findVisibleById(id, scope).orElseThrow(NotFoundException::new);
        }

        private RecordView view(E record) {
            return new RecordView(record.getId(), record.getClientId(), toForm.apply(record));
        }
    }
}
