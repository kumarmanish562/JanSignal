package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.reconciliation.domain.FieldDifference;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class OperationalComparisonServiceTests {

    @Test
    void detectsChangedAddedAndUnchangedFieldsBetweenPlatform2AndPlatform4() {
        CurrentPublicationItem current = new CurrentPublicationItem();
        current.setAnnouncementId("ann-1");
        current.setCategory("GENERAL");
        SubjectReferenceEmbeddable curRef = new SubjectReferenceEmbeddable();
        curRef.setSubjectType("TRAIN");
        curRef.setSubjectIdentifier("12855");
        curRef.setOccurrenceKey("DEMO-001");
        current.setSubjectReference(curRef);
        current.setTitle("Train 12855 Arrival");
        current.setMessage("Train number 12855 will arrive at platform number 2.");
        current.setLocation("Platform 2");
        current.setPriority("NORMAL");

        Announcement aggregate = new Announcement(
                "ann-1", "ten-demo-01", "ven-demo-rail-01",
                DomainType.RAILWAY, AnnouncementCategory.PLATFORM_CHANGE,
                new SubjectReference("TRAIN", "12855", "DEMO-001", "TRAIN 12855"),
                2, 2, 1, 1L, 1L, "op-1", Instant.now(), Instant.now());

        AnnouncementVersion candidate = new AnnouncementVersion(
                "ann-1", 2,
                new AnnouncementContent(
                        "Train 12855 Platform Change",
                        "Train number 12855 will now arrive at Platform 4 instead of Platform 2.",
                        "Platform 4",
                        null,
                        "Proceed to Platform 4",
                        AnnouncementPriority.HIGH,
                        "en",
                        Map.of(),
                        null),
                VerificationStatus.VERIFIED,
                PublicationStatus.NOT_PUBLISHED,
                "fp-v2",
                1L,
                null,
                null,
                Instant.now());

        List<FieldDifference> diffs = OperationalComparisonService.compare(current, aggregate, candidate);

        assertThat(diffs).anySatisfy(d -> {
            assertThat(d.field()).isEqualTo("location");
            assertThat(d.currentValue()).isEqualTo("Platform 2");
            assertThat(d.candidateValue()).isEqualTo("Platform 4");
            assertThat(d.differenceType()).isEqualTo("CHANGED");
            assertThat(d.requiresReview()).isTrue();
        });
        assertThat(diffs).anySatisfy(d -> {
            assertThat(d.field()).isEqualTo("requiredAction");
            assertThat(d.differenceType()).isEqualTo("ADDED");
        });
        assertThat(diffs).anySatisfy(d -> {
            assertThat(d.field()).isEqualTo("subjectIdentifier");
            assertThat(d.currentValue()).isEqualTo("12855");
            assertThat(d.differenceType()).isEqualTo("UNCHANGED");
        });
    }
}
