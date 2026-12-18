package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryRequest;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockItem;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockRepository;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;

class ReconciliationCorrectnessTests {

    @Test
    void authoritativeSubjectLockDiscoversOwnerWhenGsi2IsEmpty() {
        AnnouncementRepository annRepo = Mockito.mock(AnnouncementRepository.class);
        CurrentPublicationRepository pubRepo = Mockito.mock(CurrentPublicationRepository.class);
        SubjectLockRepository lockRepo = Mockito.mock(SubjectLockRepository.class);

        String tenantId = "ten-1";
        String venueId = "ven-1";
        String ownerAnnId = "ann-owner-1";
        String incomingAnnId = "ann-incoming-2";

        SubjectLockItem lock = new SubjectLockItem();
        lock.setAnnouncementId(ownerAnnId);
        when(lockRepo.findLock(tenantId, venueId, "RAILWAY", "TRAIN", "12855", "2026-12-18", "PLATFORM_CHANGE"))
                .thenReturn(Optional.of(lock));

        CurrentPublicationItem current = new CurrentPublicationItem();
        current.setTenantId(tenantId);
        current.setVenueId(venueId);
        current.setAnnouncementId(ownerAnnId);
        current.setPublishedVersionNumber(1);
        current.setPublicationRevision(1L);
        current.setCategory("PLATFORM_CHANGE");
        current.setTitle("Train 12855");
        current.setMessage("Platform 2");
        current.setLocation("Platform 2");
        current.setPriority(AnnouncementPriority.HIGH.name());
        current.setExpiresAt(Instant.now().plusSeconds(3600));
        when(pubRepo.findCurrent(tenantId, venueId, incomingAnnId)).thenReturn(Optional.empty());
        when(pubRepo.findCurrent(tenantId, venueId, ownerAnnId)).thenReturn(Optional.of(current));

        // Simulate GSI2 eventual consistency delay (empty result)
        when(annRepo.findBySubjectOccurrence(any(), any(), any(), any(), any(), anyInt(), any()))
                .thenReturn(new PagedResult<>(List.of(), null));

        CandidateDiscoveryService service = new CandidateDiscoveryService(annRepo, pubRepo, lockRepo);
        SubjectReference ref = new SubjectReference("TRAIN", "12855", "2026-12-18", "Train 12855");
        SubjectIdentity subId = SubjectIdentity.from(tenantId, venueId, DomainType.RAILWAY, null, ref);

        CandidateDiscoveryResult result = service.discover(new CandidateDiscoveryRequest(
                tenantId, venueId, DomainType.RAILWAY, null,
                incomingAnnId, 1, subId, AnnouncementCategory.PLATFORM_CHANGE, Instant.now()));

        assertThat(result.status()).isEqualTo(CandidateDiscoveryStatus.AUTHORITATIVE_FOUND);
        assertThat(result.authoritativeCurrent()).isNotNull();
        assertThat(result.authoritativeCurrent().announcementId()).isEqualTo(ownerAnnId);
        assertThat(result.discoveryReasons()).contains("AUTHORITATIVE_SUBJECT_LOCK_CHECKED");
    }

    @Test
    void leadingZeroIdentifiersAndDifferentOccurrenceDatesRemainDistinct() {
        SubjectIdentity train12855 = SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "2026-12-18", "Train 12855"));
        SubjectIdentity train012855 = SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "012855", "2026-12-18", "Train 012855"));
        SubjectIdentity nextDay = SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "2026-12-19", "Train 12855"));

        assertThat(train12855.subjectIdentifier()).isNotEqualTo(train012855.subjectIdentifier());
        assertThat(train12855.occurrenceKey()).isNotEqualTo(nextDay.occurrenceKey());
    }
}
