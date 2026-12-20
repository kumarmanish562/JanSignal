package com.nobitech.jansignal.observability;

import com.nobitech.jansignal.announcement.application.PublicFeedChangeEvent;
import com.nobitech.jansignal.announcement.application.PublicFeedSseBroker;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Low-cardinality process-lifetime operational metrics via Micrometer.
 * Never attaches high-cardinality labels (tenantId, announcementId, actorId).
 */
@Component
public class OperationalMetricsService {

    private final MeterRegistry registry;
    private final AtomicLong publishedCount = new AtomicLong(0);
    private final AtomicLong supersededCount = new AtomicLong(0);
    private final AtomicLong withdrawnCount = new AtomicLong(0);

    public OperationalMetricsService(
            ObjectProvider<MeterRegistry> meterRegistryProvider,
            ObjectProvider<PublicFeedSseBroker> sseBrokerProvider) {
        this.registry = meterRegistryProvider.getIfAvailable();
        PublicFeedSseBroker sseBroker = sseBrokerProvider.getIfAvailable();
        if (this.registry != null && sseBroker != null) {
            Gauge.builder("jansignal.sse.connections.active", sseBroker, PublicFeedSseBroker::totalActiveConnections)
                    .description("Active public SSE connections on this backend instance")
                    .register(this.registry);
        }
    }

    @EventListener
    public void onPublicationEvent(PublicFeedChangeEvent event) {
        if (event == null || event.eventType() == null) {
            return;
        }
        String outcome = event.eventType().trim().toLowerCase();
        switch (outcome) {
            case "published" -> publishedCount.incrementAndGet();
            case "superseded" -> supersededCount.incrementAndGet();
            case "withdrawn" -> withdrawnCount.incrementAndGet();
            default -> { }
        }
        if (registry != null) {
            Counter.builder("jansignal.publication.events")
                    .tag("outcome", outcome)
                    .register(registry)
                    .increment();
        }
    }

    public void recordAnalyticsRequest() {
        if (registry != null) {
            Counter.builder("jansignal.analytics.requests")
                    .tag("result", "success")
                    .register(registry)
                    .increment();
        }
    }

    public ProcessMetricsSnapshot snapshot() {
        return new ProcessMetricsSnapshot(
                publishedCount.get(),
                supersededCount.get(),
                withdrawnCount.get());
    }

    public record ProcessMetricsSnapshot(
            long publicationsInProcess,
            long supersessionsInProcess,
            long withdrawalsInProcess) {
    }
}
