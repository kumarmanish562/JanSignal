package com.nobitech.jansignal.config.aws;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.util.concurrent.CancellationException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AwsExceptionClassifierTests {

    @Test
    void classifiesThrottlingAnd5xxAsRetryable() {
        AwsServiceException throttling = AwsServiceException.builder()
                .statusCode(429)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("ThrottlingException").build())
                .build();
        assertEquals(AwsFailureClassification.RETRYABLE, AwsExceptionClassifier.classify(throttling));

        AwsServiceException serverError = AwsServiceException.builder()
                .statusCode(503)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("ServiceUnavailable").build())
                .build();
        assertEquals(AwsFailureClassification.RETRYABLE, AwsExceptionClassifier.classify(serverError));
    }

    @Test
    void classifiesAuthAndAccessDeniedAsAuthenticationRequired() {
        AwsServiceException accessDenied = AwsServiceException.builder()
                .statusCode(403)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("AccessDeniedException").build())
                .build();
        assertEquals(AwsFailureClassification.AUTHENTICATION_REQUIRED, AwsExceptionClassifier.classify(accessDenied));

        AwsServiceException expired = AwsServiceException.builder()
                .statusCode(401)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("ExpiredTokenException").build())
                .build();
        assertEquals(AwsFailureClassification.AUTHENTICATION_REQUIRED, AwsExceptionClassifier.classify(expired));
    }

    @Test
    void classifiesValidationAndMissingResourceAsNonRetryable() {
        AwsServiceException validation = AwsServiceException.builder()
                .statusCode(400)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("ValidationException").build())
                .build();
        assertEquals(AwsFailureClassification.NON_RETRYABLE, AwsExceptionClassifier.classify(validation));

        AwsServiceException missing = AwsServiceException.builder()
                .statusCode(404)
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("ResourceNotFoundException").build())
                .build();
        assertEquals(AwsFailureClassification.NON_RETRYABLE, AwsExceptionClassifier.classify(missing));
    }

    @Test
    void classifiesTimeoutsAndCancellationCorrectly() {
        assertEquals(
                AwsFailureClassification.RETRYABLE,
                AwsExceptionClassifier.classify(ApiCallAttemptTimeoutException.create(5000)));
        assertEquals(
                AwsFailureClassification.UNKNOWN_OUTCOME,
                AwsExceptionClassifier.classify(ApiCallTimeoutException.create(45000)));
        assertEquals(
                AwsFailureClassification.CANCELLED,
                AwsExceptionClassifier.classify(new CancellationException("stream cancelled")));
        assertEquals(
                AwsFailureClassification.RETRYABLE,
                AwsExceptionClassifier.classify(SdkClientException.builder().message("I/O error").cause(new java.io.IOException()).build()));
    }

    @Test
    void sanitizeExtractsSafeMetadataWithoutMessageLeakage() {
        AwsServiceException ex = AwsServiceException.builder()
                .statusCode(400)
                .requestId("req-123")
                .message("Sensitive prompt or token should not appear")
                .awsErrorDetails(AwsErrorDetails.builder().errorCode("ValidationException").build())
                .build();
        AwsExceptionClassifier.AwsSanitizedError sanitized =
                AwsExceptionClassifier.sanitize("BedrockRuntime", "Converse", ex);
        assertEquals("BedrockRuntime", sanitized.service());
        assertEquals("Converse", sanitized.operation());
        assertEquals("ValidationException", sanitized.errorCode());
        assertEquals("req-123", sanitized.requestId());
        assertEquals(AwsFailureClassification.NON_RETRYABLE, sanitized.classification());
    }
}
