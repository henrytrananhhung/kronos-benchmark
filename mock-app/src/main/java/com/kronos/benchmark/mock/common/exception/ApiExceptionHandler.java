package com.kronos.benchmark.mock.common.exception;

import com.kronos.benchmark.mock.common.dto.ErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {

    @ExceptionHandler
    ResponseEntity<ErrorResponse> refused(ApiException exception) {
        return ResponseEntity.status(exception.status())
                .body(new ErrorResponse(exception.code(), exception.getMessage()));
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorResponse invalidField(MethodArgumentNotValidException exception) {
        String fields = exception.getFieldErrors().stream()
                .map(error -> error.getField() + " " + error.getDefaultMessage())
                .sorted()
                .reduce((left, right) -> left + ", " + right)
                .orElse("The request is not valid");
        return new ErrorResponse("INVALID_REQUEST", fields);
    }

    @ExceptionHandler
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    ErrorResponse notReadable(HttpMessageNotReadableException exception) {
        return new ErrorResponse("INVALID_REQUEST", "The body is not the expected JSON");
    }
}
