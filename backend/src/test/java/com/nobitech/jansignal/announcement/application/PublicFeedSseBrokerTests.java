package com.nobitech.jansignal.announcement.application;

import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PublicFeedSseBrokerTests {

    @Test
    void registersVenueScopedEmittersAndCleansUpOnShutdown() {
        PublicFeedSseBroker broker = new PublicFeedSseBroker();
        SseEmitter e1 = broker.subscribe("ten-demo-01", "ven-demo-rail-01");
        SseEmitter e2 = broker.subscribe("ten-demo-01", "ven-demo-air-01");

        assertThat(e1).isNotNull();
        assertThat(e2).isNotNull();
        assertThat(broker.activeConnectionCount("ten-demo-01", "ven-demo-rail-01")).isEqualTo(1);
        assertThat(broker.activeConnectionCount("ten-demo-01", "ven-demo-air-01")).isEqualTo(1);
        assertThat(broker.totalActiveConnections()).isEqualTo(2);

        broker.onFeedChange(new PublicFeedChangeEvent(
                "ten-demo-01", "ven-demo-rail-01", "ann-1", "PUBLISHED", Instant.now()));
        broker.sendHeartbeats();

        broker.shutdown();
        assertThat(broker.totalActiveConnections()).isEqualTo(0);
    }

    @Test
    void enforcesPerVenueConnectionLimit() {
        PublicFeedSseBroker broker = new PublicFeedSseBroker();
        for (int i = 0; i < PublicFeedSseBroker.MAX_CONNECTIONS_PER_VENUE; i++) {
            broker.subscribe("ten-1", "ven-1");
        }
        assertThatThrownBy(() -> broker.subscribe("ten-1", "ven-1"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Maximum SSE connections");
        broker.shutdown();
    }
}
