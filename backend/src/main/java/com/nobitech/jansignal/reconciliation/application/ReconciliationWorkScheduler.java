package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkRepository;
import jakarta.annotation.PreDestroy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

@Component
@ConditionalOnProperty(prefix = "jansignal.reconciliation.worker", name = "enabled", havingValue = "true")
public class ReconciliationWorkScheduler {

    private final ReconciliationWorkerProperties properties;
    private final ReconciliationWorkRepository workRepository;
    private final ReconciliationWorkRecoveryService recoveryService;
    private final ThreadPoolTaskExecutor executor;
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);

    public ReconciliationWorkScheduler(
            ReconciliationWorkerProperties properties,
            ReconciliationWorkRepository workRepository,
            ReconciliationWorkRecoveryService recoveryService) {
        this.properties = properties;
        this.workRepository = workRepository;
        this.recoveryService = recoveryService;
        ThreadPoolTaskExecutor exec = new ThreadPoolTaskExecutor();
        exec.setCorePoolSize(1);
        exec.setMaxPoolSize(properties.getMaxConcurrency());
        exec.setQueueCapacity(20);
        exec.setThreadNamePrefix("recon-worker-");
        exec.setWaitForTasksToCompleteOnShutdown(true);
        exec.setAwaitTerminationSeconds(15);
        exec.initialize();
        this.executor = exec;
    }

    @Scheduled(fixedDelayString = "${jansignal.reconciliation.worker.polling-interval-ms:10000}")
    public void pollAndProcessDueWork() {
        if (shuttingDown.get()) {
            return;
        }
        Instant now = Instant.now();
        List<ReconciliationWorkItem> due = workRepository.findDueWork(now, properties.getBatchSize());
        for (ReconciliationWorkItem item : due) {
            if (shuttingDown.get()) {
                break;
            }
            long expectedRev = item.getWorkRevision() == null ? 1L : item.getWorkRevision();
            String claimId = UUID.randomUUID().toString();
            if (workRepository.tryClaimWork(
                    item, expectedRev, properties.getWorkerId(), claimId,
                    now, now.plusSeconds(properties.getLeaseDurationSeconds()))) {
                submit(() -> recoveryService.processWork(item.getTenantId(), item.getVenueId(), item.getWorkId()));
            }
        }
    }

    public boolean submit(Runnable task) {
        if (shuttingDown.get()) {
            return false;
        }
        executor.execute(task);
        return true;
    }

    @PreDestroy
    public void shutdown() {
        shuttingDown.set(true);
        executor.shutdown();
    }
}
