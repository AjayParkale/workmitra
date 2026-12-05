package com.workmitra.auth.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.workmitra.auth.exception.ApiException.Error;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

final class SecurityErrors {
    private final ObjectMapper json;

    SecurityErrors(ObjectMapper json) {
        this.json = json;
    }

    void write(HttpServletResponse response, Error error) throws IOException {
        response.setStatus(error.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        if (error == Error.UNAUTHORIZED) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        json.writeValue(response.getOutputStream(), error.response(List.of()));
    }
}
