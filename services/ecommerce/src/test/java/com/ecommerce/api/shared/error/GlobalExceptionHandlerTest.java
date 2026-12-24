package com.ecommerce.api.shared.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.sql.SQLException;

import org.junit.jupiter.api.Test;
import org.springframework.dao.UncategorizedDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.ServletWebRequest;

class GlobalExceptionHandlerTest {
    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void knownPostgresDeadlockIsReportedAsWriteContention() {
        var request = new MockHttpServletRequest();
        request.setRequestURI("/api/shops/00000000-0000-0000-0000-000000000001/products");
        var failure = new TestDataAccessException(new SQLException("deadlock", "40P01"));

        var response = handler.persistenceFailure(failure, new ServletWebRequest(request));

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        assertThat(response.getBody()).isInstanceOf(org.springframework.http.ProblemDetail.class);
        assertThat(((org.springframework.http.ProblemDetail) response.getBody()).getProperties())
                .containsEntry("code", "WRITE_CONTENTION");
    }

    private static final class TestDataAccessException extends UncategorizedDataAccessException {
        private TestDataAccessException(SQLException cause) {
            super("deadlock", cause);
        }
    }
}
