package com.workmitra.auth.exception;

import com.workmitra.auth.exception.ApiException.Error;
import com.workmitra.auth.exception.ApiException.ErrorResponse;
import com.workmitra.auth.exception.ApiException.FieldIssue;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ErrorResponse> handle(ApiException failure) {
        var response = ResponseEntity.status(failure.error().status());
        if (failure.error() == Error.UNAUTHORIZED) {
            response.header(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        return response.body(failure.response());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<ErrorResponse> invalidJson() {
        return handle(ApiException.validation(List.of(new FieldIssue(null, "INVALID_JSON"))));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<ErrorResponse> forbidden() {
        return handle(new ApiException(Error.FORBIDDEN));
    }

    @ExceptionHandler(RuntimeException.class)
    ResponseEntity<ErrorResponse> unexpected(RuntimeException failure) {
        LOG.error("Unexpected API failure ({})", failure.getClass().getSimpleName());
        return handle(new ApiException(Error.INTERNAL_ERROR));
    }
}
