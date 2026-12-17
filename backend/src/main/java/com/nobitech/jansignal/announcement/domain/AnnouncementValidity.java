package com.nobitech.jansignal.announcement.domain;

import java.time.Instant;

public record AnnouncementValidity(Instant expiresAt) {

    public boolean isActiveAt(Instant now) {
        if (now == null) {
            throw new IllegalArgumentException("now must not be null");
        }
        return expiresAt == null || expiresAt.isAfter(now);
    }

    public boolean isExpiredAt(Instant now) {
        return !isActiveAt(now);
    }
}
