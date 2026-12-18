package com.nobitech.jansignal.config.aws;

import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.ApiCallAttemptTimeoutException;
import software.amazon.awssdk.core.exception.ApiCallTimeoutException;
import software.amazon.awssdk.core.exception.SdkClientException;

import java.util.Set;
import java.util.concurrent.CancellationException;

public final class AwsExceptionClassifier {

    private static final Set<String> AUTH_ERROR_CODES = Set.of(
            "ExpiredToken",
            "ExpiredTokenException",
            "InvalidClientTokenId",
            "UnrecognizedClientException",
            "InvalidSignatureException",
            "SignatureDoesNotMatch",
            "AccessDenied",
            "AccessDeniedException"
    );

    private static final Set<String> THROTTLING_CODES = Set.of(
            "Throttling",
            "ThrottlingException",
            "ProvisionedThroughputExceededException",
            "RequestLimitExceeded",
            "TooManyRequestsException"
    );

    private static final Set<String> NON_RETRYABLE_CODES = Set.of(
            "ValidationException",
            "BadRequestException",
            "ResourceNotFoundException",
            "NoSuchBucket",
            "NoSuchKey",
            "UnsupportedOperationException"
    );

    private AwsExceptionClassifier() {
    }

    public record AwsSanitizedError(
            String service,
            String operation,
            String errorCode,
            String requestId,
            AwsFailureClassification classification) {
    }

    public static AwsFailureClassification classify(Throwable throwable) {
        if (throwable == null) {
            return AwsFailureClassification.NON_RETRYABLE;
        }
        if (throwable instanceof CancellationException) {
            return AwsFailureClassification.CANCELLED;
        }
        if (throwable instanceof ApiCallTimeoutException) {
            return AwsFailureClassification.UNKNOWN_OUTCOME;
        }
        if (throwable instanceof ApiCallAttemptTimeoutException) {
            return AwsFailureClassification.RETRYABLE;
        }
        if (throwable instanceof AwsServiceException serviceEx) {
            String code = serviceEx.awsErrorDetails() != null ? serviceEx.awsErrorDetails().errorCode() : null;
            if (code != null && AUTH_ERROR_CODES.contains(code)) {
                return AwsFailureClassification.AUTHENTICATION_REQUIRED;
            }
            if (code != null && THROTTLING_CODES.contains(code)) {
                return AwsFailureClassification.RETRYABLE;
            }
            if (code != null && NON_RETRYABLE_CODES.contains(code)) {
                return AwsFailureClassification.NON_RETRYABLE;
            }
            if (serviceEx.isThrottlingException() || serviceEx.statusCode() >= 500) {
                return AwsFailureClassification.RETRYABLE;
            }
            return AwsFailureClassification.NON_RETRYABLE;
        }
        if (throwable instanceof SdkClientException clientEx) {
            return (clientEx.retryable() || clientEx.getCause() instanceof java.io.IOException)
                    ? AwsFailureClassification.RETRYABLE
                    : AwsFailureClassification.NON_RETRYABLE;
        }
        return AwsFailureClassification.NON_RETRYABLE;
    }

    public static AwsSanitizedError sanitize(String service, String operation, Throwable throwable) {
        AwsFailureClassification classification = classify(throwable);
        String errorCode = throwable.getClass().getSimpleName();
        String requestId = null;
        if (throwable instanceof AwsServiceException serviceEx) {
            if (serviceEx.awsErrorDetails() != null && serviceEx.awsErrorDetails().errorCode() != null) {
                errorCode = serviceEx.awsErrorDetails().errorCode();
            }
            requestId = serviceEx.requestId();
        }
        return new AwsSanitizedError(service, operation, errorCode, requestId, classification);
    }
}
