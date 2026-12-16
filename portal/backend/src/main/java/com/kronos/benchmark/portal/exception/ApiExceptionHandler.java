package com.kronos.benchmark.portal.exception;

import com.kronos.benchmark.core.exception.KronosException;
import com.kronos.benchmark.portal.dto.response.ErrorResponse;
import java.util.List;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {

    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler
    ResponseEntity<ErrorResponse> refused(PortalException exception) {
        return ResponseEntity.status(exception.status())
                .body(new ErrorResponse(exception.code(), exception.getMessage(), exception.issues()));
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorResponse invalidField(MethodArgumentNotValidException exception) {
        String fields = exception.getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .sorted()
                .collect(Collectors.joining(", "));
        return new ErrorResponse("INVALID_REQUEST", fields, List.of());
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorResponse notReadable(HttpMessageNotReadableException exception) {
        // The original message could quote a management key.
        return new ErrorResponse("INVALID_REQUEST", "The body is not the expected JSON", List.of());
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.INTERNAL_SERVER_ERROR)
    ErrorResponse internal(KronosException exception) {
        LOG.error("{}", exception.getMessage());
        return new ErrorResponse("INTERNAL_ERROR", "Kronos could not read or write its files. See the portal log",
                List.of());
    }
}
