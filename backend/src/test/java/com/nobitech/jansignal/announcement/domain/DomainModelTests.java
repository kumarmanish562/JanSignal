package com.nobitech.jansignal.announcement.domain;

import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DomainModelTests {

        @Test
        void supportsAllSixDomainsAndGeneralAnnouncements() {
                assertThat(DomainType.values()).contains(
                                DomainType.RAILWAY, DomainType.AIRPORT, DomainType.HOSPITAL,
                                DomainType.UNIVERSITY, DomainType.WEDDING, DomainType.FESTIVAL, DomainType.CUSTOM);

                SubjectReference general = new SubjectReference("GENERAL", null, "2026-12-17", "Water Advisory");
                assertThat(general.isGeneral()).isTrue();
        }

        @Test
        void preservesPriorityFeedOrdering() {
                assertThat(AnnouncementPriority.CRITICAL.feedRank()).isLessThan(AnnouncementPriority.HIGH.feedRank());
                assertThat(AnnouncementPriority.HIGH.feedRank()).isLessThan(AnnouncementPriority.NORMAL.feedRank());
                assertThat(AnnouncementPriority.NORMAL.feedRank()).isLessThan(AnnouncementPriority.LOW.feedRank());
        }

        @Test
        void defensivelyCopiesDomainAttributesAndRejectsBlankContent() {
                Map<String, String> mutable = new HashMap<>();
                mutable.put("gate", "B12");
                AnnouncementContent content = new AnnouncementContent(
                                "Gate Change", "Flight AI-402 now at B12", "Gate B12", "11:00", "Board",
                                AnnouncementPriority.HIGH, "en", mutable, Instant.now().plusSeconds(3600));

                mutable.put("gate", "Z99");
                assertThat(content.domainAttributes()).containsEntry("gate", "B12");
                assertThatThrownBy(() -> content.domainAttributes().put("x", "y"))
                                .isInstanceOf(UnsupportedOperationException.class);
                assertThatThrownBy(() -> new AnnouncementContent(" ", "msg", null, null, null, null, "en", null, null))
                                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        void separatesCreatedVerifiedAndPublishedVersions() {
                Instant now = Instant.now();
                Announcement ann = new Announcement(
                                "ann-1", "t1", "v1", DomainType.HOSPITAL, AnnouncementCategory.QUEUE_UPDATE,
                                new SubjectReference("CLINIC", "ORTHO", "2026-12-17-AM", "Ortho OPD"),
                                3, 2, 1, 5L, 1L, "op-1", now, now);

                assertThat(ann.latestCreatedVersion()).isEqualTo(3);
                assertThat(ann.latestVerifiedVersion()).isEqualTo(2);
                assertThat(ann.currentlyPublishedVersion()).isEqualTo(1);

                VerificationDecision decision = new VerificationDecision(2, VerificationStatus.VERIFIED, "ver-1",
                                "fp-2", now, null);
                assertThat(decision.status()).isEqualTo(VerificationStatus.VERIFIED);

                CurrentPublication pub = new CurrentPublication(
                                "ann-1", "t1", "v1", 1, 1L, AnnouncementCategory.QUEUE_UPDATE,
                                new AnnouncementContent("Ortho OPD", "Room 204", "Room 204", "10:00", "Wait",
                                                AnnouncementPriority.NORMAL, "en", Map.of(), now.plusSeconds(3600)),
                                ann.subjectReference(), "fp-1", now);
                assertThat(pub.publishedVersionNumber()).isEqualTo(1);
        }
}
