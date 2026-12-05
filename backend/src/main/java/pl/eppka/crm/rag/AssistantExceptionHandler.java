package pl.eppka.crm.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import pl.eppka.crm.api.ApiError;
import pl.eppka.crm.common.CrmException;

@Slf4j
@RestControllerAdvice(assignableTypes = AssistantController.class)
class AssistantExceptionHandler {

    @ExceptionHandler(CrmException.class)
    ResponseEntity<ApiError> crm(CrmException error) {
        return jsonError(error.getStatus().value(), error.getMessage());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ApiError> missingHeader() {
        return jsonError(403, "Brak nagłówka X-CRM.");
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> invalidInput() {
        return jsonError(400, "Nieprawidłowe dane żądania.");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected(Exception error) {
        if (error instanceof ErrorResponse response) {
            return jsonError(response.getStatusCode().value(), response.getBody().getDetail());
        }
        log.error("Assistant request failed", error);
        return jsonError(500, "Błąd serwera.");
    }

    private static ResponseEntity<ApiError> jsonError(int status, String message) {
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).body(new ApiError(status, message));
    }
}
