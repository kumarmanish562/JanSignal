package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.persistence.AnnouncementItem;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryRequest;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CandidateDiscoveryTests {

    @Mock
    private AnnouncementRepository announcementRepository;

    @Mock
    private CurrentPublicationRepository currentPublicationRepository;

    private final Instant now = Instant.parse("2026-12-17T16:00:00Z");

    @Test
    void discoversSameAggregateCurrentDeduplicatesAndExcludesExpiredOrSelf() {
        CandidateDiscoveryService service = new CandidateDiscoveryService(announcementRepository, currentPublicationRepository);
        SubjectIdentity sub = SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855"));

        CurrentPublicationItem currentV1 = currentItem("t1", "v1", "ann-1", 1, 1L, "Platform 2", now.plusSeconds(3600));
        CurrentPublicationItem expiredOther = currentItem("t1", "v1", "ann-exp", 1, 1L, "Platform 3", now.minusSeconds(10));

        AnnouncementItem gsiItem1 = new AnnouncementItem();
        gsiItem1.setAnnouncementId("ann-1");
        AnnouncementItem gsiItemExp = new AnnouncementItem();
        gsiItemExp.setAnnouncementId("ann-exp");

        when(currentPublicationRepository.findCurrent("t1", "v1", "ann-1")).thenReturn(Optional.of(currentV1));
        when(currentPublicationRepository.findCurrent("t1", "v1", "ann-exp")).thenReturn(Optional.of(expiredOther));
        when(announcementRepository.findBySubjectOccurrence(eq("t1"), eq("v1"), eq("TRAIN"), eq("12855"), eq("DEMO-001"), anyInt(), any()))
                .thenReturn(new PagedResult<>(List.of(gsiItem1, gsiItemExp), null));

        CandidateDiscoveryRequest req = new CandidateDiscoveryRequest(
                "t1", "v1", DomainType.RAILWAY, null, "ann-1", 2, sub, AnnouncementCategory.PLATFORM_CHANGE, now);

        CandidateDiscoveryResult result = service.discover(req);
        assertThat(result.status()).isEqualTo(CandidateDiscoveryStatus.AUTHORITATIVE_FOUND);
        assertThat(result.authoritativeCurrent()).isNotNull();
        assertThat(result.authoritativeCurrent().versionNumber()).isEqualTo(1);
        assertThat(result.candidates()).hasSize(1);
    }

    @Test
    void generalAnnouncementsUseConservativePolicy() {
        CandidateDiscoveryService service = new CandidateDiscoveryService(announcementRepository, currentPublicationRepository);
        when(currentPublicationRepository.findCurrent("t1", "v1", "ann-gen")).thenReturn(Optional.empty());

        CandidateDiscoveryRequest req = new CandidateDiscoveryRequest(
                "t1", "v1", DomainType.HOSPITAL, null, "ann-gen", 1, null, AnnouncementCategory.GENERAL, now);

        CandidateDiscoveryResult result = service.discover(req);
        assertThat(result.status()).isEqualTo(CandidateDiscoveryStatus.INSUFFICIENT_SUBJECT_IDENTITY);
        assertThat(result.candidates()).isEmpty();
        assertThat(result.discoveryReasons()).contains("GENERAL_CONSERVATIVE_POLICY");
    }

    private CurrentPublicationItem currentItem(
            String t, String v, String annId, int ver, long pubRev, String loc, Instant expiresAt) {
        CurrentPublicationItem cp = new CurrentPublicationItem();
        cp.setTenantId(t);
        cp.setVenueId(v);
        cp.setAnnouncementId(annId);
        cp.setPublishedVersionNumber(ver);
        cp.setPublicationRevision(pubRev);
        cp.setCategory("PLATFORM_CHANGE");
        cp.setTitle("Title");
        cp.setMessage("Message");
        cp.setLocation(loc);
        cp.setPriority("HIGH");
        cp.setPublishedAt(now.minusSeconds(60));
        cp.setExpiresAt(expiresAt);
        return cp;
    }
}
