package com.nobitech.jansignal.announcement.application;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * In-memory venue-scoped Server-Sent Events broadcaster for single-instance deployment.
 * Transmits only minimal invalidation payloads (never internal tenant IDs, operator data, or unpublished drafts).
 */
@Component
public class PublicFeedSseBroker {

    private static final Logger log = LoggerFactory.getLogger(PublicFeedSseBroker.class);
    public static final long EMITTER_TIMEOUT_MS = 300_000L;
    public static final int MAX_CONNECTIONS_PER_VENUE = 100;
    public static final int MAX_GLOBAL_CONNECTIONS = 500;

    private final ConcurrentHashMap<String, CopyOnWriteArrayList<SseEmitter>> venueEmitters = new ConcurrentHashMap<>();
    private final AtomicInteger totalConnections = new AtomicInteger(0);

    public SseEmitter subscribe(String tenantId, String venueId) {
        while (true) {
            int current = totalConnections.get();
            if (current >= MAX_GLOBAL_CONNECTIONS) {
                throw new IllegalStateException("Maximum global SSE connections reached.");
            }
            if (totalConnections.compareAndSet(current, current + 1)) {
                break;
            }
        }
        String key = venueKey(tenantId, venueId);
        CopyOnWriteArrayList<SseEmitter> list = venueEmitters.computeIfAbsent(key, k -> new CopyOnWriteArrayList<>());
        SseEmitter emitter = new SseEmitter(EMITTER_TIMEOUT_MS);
        synchronized (list) {
            if (list.size() >= MAX_CONNECTIONS_PER_VENUE) {
                totalConnections.updateAndGet(c -> Math.max(0, c - 1));
                throw new IllegalStateException("Maximum SSE connections reached for this venue.");
            }
            list.add(emitter);
        }

        Runnable cleanup = () -> removeEmitter(key, emitter);
        emitter.onCompletion(cleanup);
        emitter.onTimeout(() -> {
            emitter.complete();
            cleanup.run();
        });
        emitter.onError(ex -> cleanup.run());

        try {
            emitter.send(SseEmitter.event()
                    .name("connected")
                    .data(Map.of("status", "CONNECTED", "occurredAt", Instant.now().toString()),
                            MediaType.APPLICATION_JSON));
        } catch (IOException | IllegalStateException ex) {
            cleanup.run();
        }
        return emitter;
    }

    @EventListener
    public void onFeedChange(PublicFeedChangeEvent event) {
        if (event == null || event.tenantId() == null || event.venueId() == null) {
            return;
        }
        String key = venueKey(event.tenantId(), event.venueId());
        List<SseEmitter> emitters = venueEmitters.get(key);
        if (emitters == null || emitters.isEmpty()) {
            return;
        }

        Map<String, String> payload = Map.of(
                "type", event.eventType(),
                "announcementId", event.announcementId() == null ? "" : event.announcementId(),
                "occurredAt", (event.occurredAt() == null ? Instant.now() : event.occurredAt()).toString());

        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event()
                        .name("feed-updated")
                        .data(payload, MediaType.APPLICATION_JSON));
            } catch (Exception ex) {
                log.debug("Removing dead SSE emitter for venue key={}: {}", key, ex.getMessage());
                removeEmitter(key, emitter);
            }
        }
    }

    @Scheduled(fixedRate = 25_000L)
    public void sendHeartbeats() {
        String now = Instant.now().toString();
        for (Map.Entry<String, CopyOnWriteArrayList<SseEmitter>> entry : venueEmitters.entrySet()) {
            String key = entry.getKey();
            for (SseEmitter emitter : entry.getValue()) {
                try {
                    emitter.send(SseEmitter.event()
                            .name("heartbeat")
                            .data(Map.of("ts", now), MediaType.APPLICATION_JSON));
                } catch (Exception ex) {
                    removeEmitter(key, emitter);
                }
            }
        }
    }

    @PreDestroy
    public void shutdown() {
        for (CopyOnWriteArrayList<SseEmitter> list : venueEmitters.values()) {
            for (SseEmitter emitter : list) {
                try {
                    emitter.complete();
                } catch (Exception ignored) {
                    // ignore shutdown error
                }
            }
            list.clear();
        }
        venueEmitters.clear();
        totalConnections.set(0);
    }

    public int activeConnectionCount(String tenantId, String venueId) {
        List<SseEmitter> list = venueEmitters.get(venueKey(tenantId, venueId));
        return list == null ? 0 : list.size();
    }

    public int totalActiveConnections() {
        return totalConnections.get();
    }

    private void removeEmitter(String key, SseEmitter emitter) {
        CopyOnWriteArrayList<SseEmitter> list = venueEmitters.get(key);
        if (list != null && list.remove(emitter)) {
            totalConnections.updateAndGet(c -> Math.max(0, c - 1));
            if (list.isEmpty()) {
                venueEmitters.remove(key, list);
            }
        }
    }

    private static String venueKey(String tenantId, String venueId) {
        return tenantId.trim().toLowerCase() + "#" + venueId.trim().toLowerCase();
    }
}
