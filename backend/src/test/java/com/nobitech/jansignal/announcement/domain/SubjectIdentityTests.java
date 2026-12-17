package com.nobitech.jansignal.announcement.domain;

import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SubjectIdentityTests {

    @ParameterizedTest
    @CsvSource({
            "RAILWAY, TRAIN, 12855, DEMO-001",
            "AIRPORT, FLIGHT, AI-402, 2026-12-17",
            "HOSPITAL, TOKEN, Q102, 2026-12-17-AM",
            "UNIVERSITY, EXAM, CS101, 2026-12-17-MORNING",
            "WEDDING, CEREMONY, SANGEET, 2026-12-17",
            "FESTIVAL, STAGE, MAIN, 2026-12-17-NIGHT"
    })
    void supportsAllSixDomainsWithSameSubjectIdentity(
            DomainType domain, String subjectType, String subjectId, String occurrence) {
        SubjectReference ref1 = new SubjectReference(subjectType, subjectId, occurrence, "Label A");
        SubjectReference ref2 = new SubjectReference(subjectType, subjectId, occurrence, "Label B");

        SubjectIdentity id1 = SubjectIdentity.from("t1", "v1", domain, null, ref1);
        SubjectIdentity id2 = SubjectIdentity.from("t1", "v1", domain, null, ref2);

        assertThat(id1).isEqualTo(id2);
        assertThat(DynamoDbKeyFactory.subjectLockKey(
                id1.tenantId(), id1.venueId(), id1.domainNamespace(),
                id1.subjectType(), id1.subjectIdentifier(), id1.occurrenceKey(), "DELAY").pk())
                .isEqualTo(DynamoDbKeyFactory.subjectLockKey(
                        id2.tenantId(), id2.venueId(), id2.domainNamespace(),
                        id2.subjectType(), id2.subjectIdentifier(), id2.occurrenceKey(), "DELAY").pk());
    }

    @Test
    void separatesOccurrencesTenantsVenuesAndCustomDomains() {
        SubjectReference refDay1 = new SubjectReference("TRAIN", "12855", "2026-12-17", "Train 12855");
        SubjectReference refDay2 = new SubjectReference("TRAIN", "12855", "2026-12-18", "Train 12855");

        assertThat(SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null, refDay1))
                .isNotEqualTo(SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null, refDay2));
        assertThat(SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null, refDay1))
                .isNotEqualTo(SubjectIdentity.from("t2", "v1", DomainType.RAILWAY, null, refDay1));
        assertThat(SubjectIdentity.from("t1", "v1", DomainType.CUSTOM, "MALL", refDay1))
                .isNotEqualTo(SubjectIdentity.from("t1", "v1", DomainType.CUSTOM, "METRO", refDay1));
    }

    @Test
    void rejectsMalformedIdentifiableSubjectsAndGeneralStrictIdentity() {
        assertThatThrownBy(() -> new SubjectReference("TRAIN", " ", "2026-12-17", "Train"))
                .isInstanceOf(IllegalArgumentException.class);

        SubjectReference general = new SubjectReference("GENERAL", null, "2026-12-17", "Water Advisory");
        assertThat(general.isGeneral()).isTrue();
        assertThatThrownBy(() -> SubjectIdentity.from("t1", "v1", DomainType.RAILWAY, null, general))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void validatesActorIdentityAndAnnouncementValidityBoundaries() {
        ActorIdentity a1 = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_pool1", "sub-1");
        ActorIdentity a2 = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_pool2", "sub-1");
        assertThat(a1).isNotEqualTo(a2);

        Instant exp = Instant.parse("2026-12-17T12:00:00Z");
        AnnouncementValidity validity = new AnnouncementValidity(exp);
        assertThat(validity.isActiveAt(exp.minusSeconds(1))).isTrue();
        assertThat(validity.isActiveAt(exp)).isFalse();
        assertThat(validity.isExpiredAt(exp)).isTrue();
    }
}
