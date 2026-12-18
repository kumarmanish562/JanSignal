package com.nobitech.jansignal.reconciliation.application;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;

class RetryBackoffPolicyTests {

    @Test
    void exponentialBackoffCapsAtMaxDelayAndNeverOverflows() {
        Duration d1 = RetryBackoffPolicy.nextDelay(1, 5, 300, null);
        Duration d2 = RetryBackoffPolicy.nextDelay(2, 5, 300, null);
        Duration d3 = RetryBackoffPolicy.nextDelay(3, 5, 300, null);
        Duration d50 = RetryBackoffPolicy.nextDelay(50, 5, 300, new Random(42));

        assertThat(d1).isEqualTo(Duration.ofSeconds(5));
        assertThat(d2).isEqualTo(Duration.ofSeconds(10));
        assertThat(d3).isEqualTo(Duration.ofSeconds(20));
        assertThat(d50).isLessThanOrEqualTo(Duration.ofSeconds(300));
        assertThat(d50).isGreaterThanOrEqualTo(Duration.ofSeconds(5));
    }
}
