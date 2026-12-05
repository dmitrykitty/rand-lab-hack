package pl.eppka.crm.common;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.NoHandlerFoundException;
import pl.eppka.crm.api.ApiError;

/** Request mapping errors can occur before MVC has selected a controller. */
@RestControllerAdvice
public class RequestMappingExceptionHandler {

    @ExceptionHandler({HttpRequestMethodNotSupportedException.class, HttpMediaTypeNotSupportedException.class,
            HttpMediaTypeNotAcceptableException.class, NoHandlerFoundException.class})
    ResponseEntity<?> mappingError(Exception error, HttpServletRequest request) {
        ErrorResponse response = (ErrorResponse) error;
        var result = ResponseEntity.status(response.getStatusCode()).headers(response.getHeaders());
        String detail = response.getBody().getDetail();
        if (request.getRequestURI().startsWith(request.getContextPath() + "/asystent/api/")) {
            return result.contentType(MediaType.APPLICATION_JSON)
                    .body(new ApiError(response.getStatusCode().value(), detail));
        }
        return result.contentType(MediaType.TEXT_PLAIN).body(detail);
    }
}
