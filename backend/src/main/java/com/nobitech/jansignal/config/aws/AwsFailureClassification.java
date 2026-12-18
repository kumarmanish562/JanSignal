package com.nobitech.jansignal.config.aws;

public enum AwsFailureClassification {
    RETRYABLE,
    NON_RETRYABLE,
    AUTHENTICATION_REQUIRED,
    UNKNOWN_OUTCOME,
    CANCELLED
}
