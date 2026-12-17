package com.nobitech.jansignal.common.persistence;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DynamoDbKeyFactoryTests {

    @Test
    void generatesExactAnnouncementAggregateKeys() {
        DynamoDbKey meta = DynamoDbKeyFactory.announcementMetaKey("wr-rail", "mmct", "ann-1");
        DynamoDbKey ver = DynamoDbKeyFactory.announcementVersionKey("wr-rail", "mmct", "ann-1", 1);
        DynamoDbKey cur = DynamoDbKeyFactory.currentPublicationKey("wr-rail", "mmct", "ann-1");

        assertThat(meta.pk()).isEqualTo("TENANT#wr-rail#VENUE#mmct#ANN#ann-1");
        assertThat(meta.sk()).isEqualTo("META");
        assertThat(ver.sk()).isEqualTo("VERSION#000001");
        assertThat(cur.sk()).isEqualTo("CURRENT");
    }

    @Test
    void preservesNumericVersionOrderingAndRejectsBounds() {
        assertThat(DynamoDbKeyFactory.formatVersion(9))
                .isLessThan(DynamoDbKeyFactory.formatVersion(10));
        assertThatThrownBy(() -> DynamoDbKeyFactory.formatVersion(0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DynamoDbKeyFactory.formatVersion(1_000_000))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsDelimitersAndInvalidIds() {
        assertThatThrownBy(() -> DynamoDbKeyFactory.tenantKey("bad#tenant"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> DynamoDbKeyFactory.venueKey("t1", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void isolatesRecurringSubjectOccurrencesAndCallers() {
        DynamoDbKey day1 = DynamoDbKeyFactory.subjectLockKey(
                "wr-rail", "mmct", "RAILWAY", "TRAIN", "12951", "2026-12-17", "DELAY");
        DynamoDbKey day2 = DynamoDbKeyFactory.subjectLockKey(
                "wr-rail", "mmct", "RAILWAY", "TRAIN", "12951", "2026-12-18", "DELAY");
        assertThat(day1.pk()).isNotEqualTo(day2.pk());

        DynamoDbKey idemA = DynamoDbKeyFactory.idempotencyKey("t1", "v1", "PUBLISH", "iss", "sub-a", "k1");
        DynamoDbKey idemB = DynamoDbKeyFactory.idempotencyKey("t1", "v1", "PUBLISH", "iss", "sub-b", "k1");
        DynamoDbKey idemGlobal = DynamoDbKeyFactory.idempotencyKey("t1", null, "TENANT_OP", "iss", "sub-a", "k1");
        assertThat(idemA.pk()).isNotEqualTo(idemB.pk());
        assertThat(idemGlobal.pk()).contains("#GLOBAL#");
    }

    @Test
    void formatsUtcAuditTimestampsChronologically() {
        DynamoDbKey e1 = DynamoDbKeyFactory.auditEventKey("t1", "v1", "a1", Instant.parse("2026-12-17T10:00:00.001Z"), "e1");
        DynamoDbKey e2 = DynamoDbKeyFactory.auditEventKey("t1", "v1", "a1", Instant.parse("2026-12-17T10:00:00.002Z"), "e2");
        assertThat(e1.sk()).isLessThan(e2.sk());
    }
}
