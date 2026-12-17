package com.nobitech.jansignal.common.api.pagination;

public record CursorContext(
        String queryType,
        String tenantId,
        String venueId,
        String announcementId,
        boolean publicScope) {

    public static CursorContext protectedQueue(String queryType, String tenantId, String venueId) {
        return new CursorContext(queryType, tenantId, venueId, null, false);
    }

    public static CursorContext versionHistory(String tenantId, String venueId, String announcementId) {
        return new CursorContext("VERSION_HISTORY", tenantId, venueId, announcementId, false);
    }

    public static CursorContext publicFeed(String tenantId, String venueId) {
        return new CursorContext("PUBLIC_FEED", tenantId, venueId, null, true);
    }
}
