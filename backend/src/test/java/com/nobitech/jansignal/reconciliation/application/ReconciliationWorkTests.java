package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationWorkStatus;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkRepository;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReconciliationWorkTests {

    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-18T10:00:00Z"), ZoneOffset.UTC);

    @Test
    void workIdIsDeterministicAndScopedByTenantAndVenue() {
        String id1 = DynamoDbKeyFactory.reconciliationWorkId("t1", "v1", "ann-1", 1, "fp-1", "RECONCILE");
        String id2 = DynamoDbKeyFactory.reconciliationWorkId("t1", "v1", "ann-1", 1, "fp-1", "RECONCILE");
        String otherVenue = DynamoDbKeyFactory.reconciliationWorkId("t1", "v2", "ann-1", 1, "fp-1", "RECONCILE");

        assertThat(id1).isEqualTo(id2);
        assertThat(id1).isNotEqualTo(otherVenue);
    }

    @Test
    void workStatusTransitionsEnforceTerminalStates() {
        assertThat(ReconciliationWorkStatus.PENDING.canTransitionTo(ReconciliationWorkStatus.COMPLETED)).isTrue();
        assertThat(ReconciliationWorkStatus.RETRYABLE.canTransitionTo(ReconciliationWorkStatus.COMPLETED)).isTrue();
        assertThat(ReconciliationWorkStatus.COMPLETED.isTerminal()).isTrue();
        assertThat(ReconciliationWorkStatus.COMPLETED.canTransitionTo(ReconciliationWorkStatus.PENDING)).isFalse();
        assertThat(ReconciliationWorkStatus.OBSOLETE.canTransitionTo(ReconciliationWorkStatus.RETRYABLE)).isFalse();
    }

    @Test
    void completedWorkIsSkippedIdempotently() {
        ReconciliationWorkRepository workRepo = Mockito.mock(ReconciliationWorkRepository.class);
        AnnouncementRepository annRepo = Mockito.mock(AnnouncementRepository.class);
        ReconciliationApplicationService reconService = Mockito.mock(ReconciliationApplicationService.class);

        ReconciliationWorkItem item = new ReconciliationWorkItem();
        item.setWorkId("rw-1");
        item.setStatus(ReconciliationWorkStatus.COMPLETED.name());
        when(workRepo.findById("t1", "v1", "rw-1")).thenReturn(Optional.of(item));

        ReconciliationWorkRecoveryService recovery = new ReconciliationWorkRecoveryService(
                workRepo, annRepo, reconService, FIXED_CLOCK);

        assertThat(recovery.processWork("t1", "v1", "rw-1")).isEqualTo(ReconciliationWorkStatus.COMPLETED);
        verifyNoInteractions(annRepo, reconService);
    }

    @Test
    void missingAnnouncementMarksWorkObsolete() {
        ReconciliationWorkRepository workRepo = Mockito.mock(ReconciliationWorkRepository.class);
        AnnouncementRepository annRepo = Mockito.mock(AnnouncementRepository.class);
        ReconciliationApplicationService reconService = Mockito.mock(ReconciliationApplicationService.class);

        ReconciliationWorkItem item = new ReconciliationWorkItem();
        item.setWorkId("rw-2");
        item.setAnnouncementId("ann-missing");
        item.setVersionNumber(1);
        item.setStatus(ReconciliationWorkStatus.PENDING.name());
        item.setWorkRevision(1L);
        when(workRepo.findById("t1", "v1", "rw-2")).thenReturn(Optional.of(item));
        when(annRepo.findMeta("t1", "v1", "ann-missing")).thenReturn(Optional.empty());

        ReconciliationWorkRecoveryService recovery = new ReconciliationWorkRecoveryService(
                workRepo, annRepo, reconService, FIXED_CLOCK);

        assertThat(recovery.processWork("t1", "v1", "rw-2")).isEqualTo(ReconciliationWorkStatus.OBSOLETE);
        assertThat(item.getLastFailureCategory()).isEqualTo("MISSING_ANNOUNCEMENT_OR_VERSION");
        assertThat(item.getWorkRevision()).isEqualTo(2L);
    }
}
