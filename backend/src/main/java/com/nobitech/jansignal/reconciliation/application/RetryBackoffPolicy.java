package com.nobitech.jansignal.reconciliation.application;

import java.time.Duration;
import java.util.Random;

public final class RetryBackoffPolicy {

    private RetryBackoffPolicy() {
    }

    public static Duration nextDelay(int attemptCount, long initialSeconds, long maxSeconds, Random random) {
        int exp = Math.max(0, Math.min(attemptCount - 1, 20));
        long base = initialSeconds * (1L << exp);
        long capped = Math.min(Math.max(base, initialSeconds), maxSeconds);
        long jitter = random == null ? 0L : (long) (random.nextDouble() * Math.max(1L, capped / 4));
        return Duration.ofSeconds(Math.min(capped + jitter, maxSeconds));
    }
}
