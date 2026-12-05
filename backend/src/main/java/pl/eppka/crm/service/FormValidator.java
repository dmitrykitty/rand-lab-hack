package pl.eppka.crm.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pl.eppka.crm.exception.BadRequestException;

/**
 * Reads "dane" of a request into a form: text values are trimmed, non-text values ignored, then Bean Validation runs.
 * The frontend shows one message, so only the first problem in field order is reported
 * (missing before too long before wrong format), the same as the legacy API did.
 */
@Component
@RequiredArgsConstructor
public class FormValidator {

    private final ObjectMapper objectMapper;
    private final Validator validator;

    public <F extends Record> F read(JsonNode data, Class<F> formType) {
        ObjectNode fields = objectMapper.createObjectNode();
        if (data != null) {
            for (Map.Entry<String, JsonNode> field : data.properties()) {
                if (field.getValue().isTextual()) {
                    String value = field.getValue().asText().strip();
                    if (value.indexOf('\0') >= 0) {  // PostgreSQL cannot store NUL in text
                        throw new BadRequestException("Pole " + field.getKey() + " ma nieprawidłową długość lub zawartość.");
                    }
                    fields.put(field.getKey(), value);
                }
            }
        }
        F form = objectMapper.convertValue(fields, formType);
        validator.validate(form).stream()
                .min(firstInFieldOrder(formType))
                .ifPresent(violation -> {
                    throw new BadRequestException(violation.getMessage());
                });
        return form;
    }

    private static Comparator<ConstraintViolation<?>> firstInFieldOrder(Class<? extends Record> formType) {
        List<String> fieldOrder = Arrays.stream(formType.getRecordComponents()).map(RecordComponent::getName).toList();
        return Comparator.<ConstraintViolation<?>>comparingInt(v -> fieldOrder.indexOf(v.getPropertyPath().toString()))
                .thenComparingInt(v -> switch (v.getConstraintDescriptor().getAnnotation()) {
                    case NotBlank notBlank -> 0;
                    case Size size -> 1;
                    default -> 2;
                });
    }
}
