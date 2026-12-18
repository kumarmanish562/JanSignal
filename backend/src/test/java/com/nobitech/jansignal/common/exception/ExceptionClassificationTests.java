package com.nobitech.jansignal.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.http.ProblemDetail;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;

import static org.assertj.core.api.Assertions.assertThat;

class ExceptionClassificationTests {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void sdkTimeoutMapsToSanitized503WithoutLeakingInternals() {
        MockHttpServletRequest req = new MockHttpServletRequest("GET", "/api/v1/auth/me");
        ApiCallTimeoutException ex = ApiCallTimeoutException.create(5000);

        ProblemDetail pd = handler.handleSdkException(ex, req);

        assertThat(pd.getStatus()).isEqualTo(503);
        assertThat(pd.getProperties()).containsEntry("code", "INFRASTRUCTURE_UNAVAILABLE");
        assertThat(pd.getProperties()).containsEntry("retryable", true);
        assertThat(pd.getDetail()).doesNotContain("5000").doesNotContain("DynamoDb");
    }
}
