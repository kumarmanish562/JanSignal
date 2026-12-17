package com.nobitech.jansignal.common.persistence;

import java.util.Objects;

public record DynamoDbKey(String pk, String sk) {
    public DynamoDbKey {
        if (pk == null || pk.isBlank()) {
            throw new IllegalArgumentException("PK must not be null or blank");
        }
        if (sk == null || sk.isBlank()) {
            throw new IllegalArgumentException("SK must not be null or blank");
        }
    }
}
