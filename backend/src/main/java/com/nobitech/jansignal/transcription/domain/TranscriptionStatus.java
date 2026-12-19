package com.nobitech.jansignal.transcription.domain;

public enum TranscriptionStatus {
    PENDING,
    SUBMITTED,
    IN_PROGRESS,
    COMPLETED,
    FAILED;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED;
    }
}
