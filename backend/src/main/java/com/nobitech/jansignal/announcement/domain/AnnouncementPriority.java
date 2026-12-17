package com.nobitech.jansignal.announcement.domain;

public enum AnnouncementPriority {
    CRITICAL(1),
    HIGH(2),
    NORMAL(3),
    LOW(4);

    private final int feedRank;

    AnnouncementPriority(int feedRank) {
        this.feedRank = feedRank;
    }

    public int feedRank() {
        return feedRank;
    }
}
