package com.ecommerce.api.shared.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.context.request.ServletWebRequest;

import com.ecommerce.api.category.application.exception.CategoryError;

class GlobalExceptionHandlerTest {
    @Test
    void leavesNonApiFailuresToTheirExistingHandling() {
        var failure = new IllegalStateException("private diagnostics");
        var request = new MockHttpServletRequest("GET", "/login");

        assertThatThrownBy(() -> new GlobalExceptionHandler().unexpected(failure, new ServletWebRequest(request)))
                .isSameAs(failure);
    }

    @Test
    void preservesFrameworkStatusAndAllowHeaderForApiRequests() throws Exception {
        var failure = new HttpRequestMethodNotSupportedException("POST", List.of("GET"));
        var request = new MockHttpServletRequest("POST", "/api/example");

        var response = new GlobalExceptionHandler().unexpected(failure, new ServletWebRequest(request));

        assertThat(response.getStatusCode().value()).isEqualTo(405);
        assertThat(response.getHeaders().getAllow()).containsExactly(HttpMethod.GET);
        assertThat(((ProblemDetail) response.getBody()).getProperties()).containsEntry("code", "METHOD_NOT_ALLOWED");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void keepsUnexpectedApiFailuresSafeAndUncacheable(CapturedOutput output) throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/example");
        var response = new GlobalExceptionHandler()
                .unexpected(
                        new IllegalStateException("private diagnostics", new IllegalArgumentException("private input")),
                        new ServletWebRequest(request));
        var problem = (ProblemDetail) response.getBody();

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(problem.getProperties()).containsEntry("code", "INTERNAL_ERROR");
        assertThat(problem.getDetail()).doesNotContain("private diagnostics");
        assertThat(output.getAll())
                .contains(
                        "Unexpected API failure",
                        "IllegalStateException",
                        "IllegalArgumentException",
                        "GlobalExceptionHandlerTest")
                .doesNotContain("private diagnostics", "private input");
    }

    @Test
    void categoryErrorKindsMapToHttpAtTheWebBoundary() {
        var handler = new GlobalExceptionHandler();
        var request = new ServletWebRequest(new MockHttpServletRequest("GET", "/api/admin/categories/123"));

        var invalid = handler.business(
                new BusinessException(CategoryError.INVALID_CATEGORY_HIERARCHY, "Invalid hierarchy."), request);
        var conflict = handler.business(
                new BusinessException(CategoryError.CATEGORY_STRUCTURE_CONFLICT, "Stale structure."), request);

        assertThat(invalid.getStatusCode().value()).isEqualTo(400);
        assertThat(conflict.getStatusCode().value()).isEqualTo(409);
        var common = handler.business(new BusinessException(CommonError.BAD_REQUEST, "Invalid request."), request);
        assertThat(common.getStatusCode().value()).isEqualTo(400);
        assertThat(((ProblemDetail) common.getBody()).getProperties()).containsEntry("code", "BAD_REQUEST");
    }

    @Test
    void unknownCategoryPersistenceConstraintIsAnInternalErrorNotAClientConflict() {
        var request = new ServletWebRequest(new MockHttpServletRequest("PUT", "/api/admin/categories/123"));
        var response = new GlobalExceptionHandler()
                .persistenceConflict(new DataIntegrityViolationException("unexpected constraint"), request);

        assertThat(response.getStatusCode().value()).isEqualTo(500);
        assertThat(((ProblemDetail) response.getBody()).getProperties()).containsEntry("code", "INTERNAL_ERROR");
    }

    @Test
    void mapsStandardCategoryOptimisticLockFailureToExistingVersionConflict() {
        var request = new ServletWebRequest(new MockHttpServletRequest("PUT", "/api/admin/categories/123"));
        var failure = new ObjectOptimisticLockingFailureException(Object.class, "123");

        var response = new GlobalExceptionHandler().persistenceConflict(failure, request);

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(((ProblemDetail) response.getBody()).getProperties())
                .containsEntry("code", "CATEGORY_VERSION_CONFLICT");
    }

    @Test
    void mapsHibernateOptimisticFailureWrappedAtTransactionCommitToBrandVersionConflict() throws Exception {
        var request = new ServletWebRequest(new MockHttpServletRequest("PUT", "/api/admin/brands/123"));
        var failure = new IllegalStateException(
                "Transaction commit failed.", new jakarta.persistence.OptimisticLockException("private diagnostics"));

        var response = new GlobalExceptionHandler().unexpected(failure, request);

        assertThat(response.getStatusCode().value()).isEqualTo(409);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        assertThat(((ProblemDetail) response.getBody()).getProperties())
                .containsEntry("code", "BRAND_VERSION_CONFLICT");
        assertThat(((ProblemDetail) response.getBody()).getDetail()).doesNotContain("private diagnostics");
    }
}
