package com.nobitech.jansignal.common.api;

public final class ApiValidationLimits {
    public static final int MAX_TITLE_LENGTH = 200;
    public static final int MAX_MESSAGE_LENGTH = 2000;
    public static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;
    public static final String IDEMPOTENCY_KEY_PATTERN = "^[A-Za-z0-9._-]+$";
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 50;

    private ApiValidationLimits() {
    }
}
