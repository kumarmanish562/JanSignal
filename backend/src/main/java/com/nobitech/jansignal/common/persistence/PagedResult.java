package com.nobitech.jansignal.common.persistence;

import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.util.List;
import java.util.Map;

public record PagedResult<T>(
        List<T> items,
        Map<String, AttributeValue> lastEvaluatedKey) {
    public boolean hasMore() {
        return lastEvaluatedKey != null && !lastEvaluatedKey.isEmpty();
    }
}
