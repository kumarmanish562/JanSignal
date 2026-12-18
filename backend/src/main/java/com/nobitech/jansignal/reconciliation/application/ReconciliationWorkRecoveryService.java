package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementMapper;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationWorkStatus;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class ReconciliationWorkRecoveryService {

    private static final Logger log = LoggerFactory.getLogger(ReconciliationWorkRecoveryService.class);

    private final ReconciliationWorkRepository workRepository;
    private final AnnouncementRepository announcementRepository;
    private final ReconciliationApplicationService reconciliationApplicationService;
    private final Clock clock;

    @Autowired
    public ReconciliationWorkRecoveryService(
            ReconciliationWorkRepository workRepository,
            AnnouncementRepository announcementRepository,
            ReconciliationApplicationService reconciliationApplicationService) {
        this(workRepository, announcementRepository, reconciliationApplicationService, Clock.systemUTC());
    }

    public ReconciliationWorkRecoveryService(
            ReconciliationWorkRepository workRepository,
            AnnouncementRepository announcementRepository,
            ReconciliationApplicationService reconciliationApplicationService,
            Clock clock) {
        this.workRepository = workRepository;
        this.announcementRepository = announcementRepository;
        this.reconciliationApplicationService = reconciliationApplicationService;
        this.clock = clock;
    }

    public ReconciliationWorkStatus processWork(String tenantId, String venueId, String workId) {
        ReconciliationWorkItem work = workRepository.findById(tenantId, venueId, workId)
                .orElseThrow(() -> new IllegalArgumentException("Reconciliation work not found: " + workId));

        ReconciliationWorkStatus currentStatus = ReconciliationWorkStatus.valueOf(work.getStatus());
        if (currentStatus.isTerminal()) {
            log.info("Skipping terminal reconciliation work workId={} status={}", workId, currentStatus);
            return currentStatus;
        }

        Instant now = clock.instant();
        Optional<Announcement> annOpt = announcementRepository.findMeta(tenantId, venueId, work.getAnnouncementId())
                .map(AnnouncementMapper::toDomain);
        Optional<AnnouncementVersion> verOpt = announcementRepository
                .findVersion(tenantId, venueId, work.getAnnouncementId(), work.getVersionNumber())
                .map(AnnouncementMapper::toDomain);

        if (annOpt.isEmpty() || verOpt.isEmpty()) {
            return markTerminal(work, ReconciliationWorkStatus.OBSOLETE, "MISSING_ANNOUNCEMENT_OR_VERSION", now);
        }

        Announcement ann = annOpt.get();
        AnnouncementVersion ver = verOpt.get();
        if (ver.verificationStatus() != VerificationStatus.VERIFIED) {
            return markTerminal(work, ReconciliationWorkStatus.OBSOLETE, "VERSION_NOT_VERIFIED", now);
        }
        if (work.getContentFingerprint() != null && !work.getContentFingerprint().equals(ver.contentFingerprint())) {
            return markTerminal(work, ReconciliationWorkStatus.FAILED_TERMINAL, "FINGERPRINT_MISMATCH", now);
        }

        try {
            reconciliationApplicationService.reconcileVerifiedVersion(ann, ver, ann.domainType(), null, now);
            return markTerminal(work, ReconciliationWorkStatus.COMPLETED, null, now);
        } catch (SdkException ex) {
            log.warn("Recoverable infrastructure failure processing reconciliation workId={}", workId);
            return markRetryable(work, "INFRASTRUCTURE_FAILURE", now);
        } catch (RuntimeException ex) {
            log.warn("Recoverable processing failure for reconciliation workId={} type={}",
                    workId, ex.getClass().getSimpleName());
            return markRetryable(work, "PROCESSING_FAILURE", now);
        }
    }

    private ReconciliationWorkStatus markTerminal(
            ReconciliationWorkItem work, ReconciliationWorkStatus target, String failureCategory, Instant now) {
        long expectedRev = work.getWorkRevision() == null ? 1L : work.getWorkRevision();
        work.setStatus(target.name());
        work.setLastFailureCategory(failureCategory);
        work.setUpdatedAt(now);
        work.setGsi1Pk(null);
        work.setGsi1Sk(null);
        if (target == ReconciliationWorkStatus.COMPLETED) {
            work.setCompletedAt(now);
        }
        work.setWorkRevision(expectedRev + 1);
        workRepository.updateWithRevision(work, expectedRev);
        return target;
    }

    private ReconciliationWorkStatus markRetryable(
            ReconciliationWorkItem work, String failureCategory, Instant now) {
        long expectedRev = work.getWorkRevision() == null ? 1L : work.getWorkRevision();
        int nextAttempts = (work.getAttemptCount() == null ? 0 : work.getAttemptCount()) + 1;
        if (nextAttempts >= 5) {
            work.setAttemptCount(nextAttempts);
            return markTerminal(work, ReconciliationWorkStatus.FAILED_TERMINAL, failureCategory, now);
        }
        java.time.Duration delay = RetryBackoffPolicy.nextDelay(nextAttempts, 5, 300, new java.util.Random());
        Instant nextAt = now.plus(delay);
        work.setStatus(ReconciliationWorkStatus.RETRYABLE.name());
        work.setAttemptCount(nextAttempts);
        work.setLastFailureCategory(failureCategory);
        work.setUpdatedAt(now);
        work.setNextEligibleAttemptAt(nextAt);
        work.setGsi1Pk("RECONWORK#DUE");
        work.setGsi1Sk(com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory.formatUtcTimestamp(nextAt) + "#" + work.getWorkId());
        work.setWorkRevision(expectedRev + 1);
        workRepository.updateWithRevision(work, expectedRev);
        return ReconciliationWorkStatus.RETRYABLE;
    }
}
