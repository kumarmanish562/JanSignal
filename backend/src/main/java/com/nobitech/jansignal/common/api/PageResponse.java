package com.nobitech.jansignal.common.api;

import java.util.List;

public record PageResponse<T>(List<T> items, String nextCursor) {
    public PageResponse {
        items = items == null ? List.of() : List.copyOf(items);
    }
}
