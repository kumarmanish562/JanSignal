package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Key;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class DynamoDbLocalTransactionsIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementTransactionRepository txRepo;
    @Autowired private AnnouncementRepository announcementRepo;
    @Autowired private CurrentPublicationRepository publicationRepo;
    @Autowired private SubjectLockRepository lockRepo;

    @Test
    void executesRailwayAndAirportSupersessionIdempotencyAndWithdrawal() {
        String tenantId = "tx-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String issuer = "https://cognito.local/pool1";
        String subject = "op-1";
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);

        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setStatus("ACTIVE");
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));

        tTable.putItem(t);
        vTable.putItem(v);
        mTable.putItem(m);

        var opActor = new AnnouncementTransactionRepository.ActorContext(issuer, subject, 1L, "OPERATOR");
        var verActor = new AnnouncementTransactionRepository.ActorContext(issuer, subject, 1L, "VERIFIER");

        String railAnnId = UUID.randomUUID().toString();
        String airAnnId = UUID.randomUUID().toString();

        try {
            // 1. Railway Demo: Train 12855, DEMO-001 (Platform 2 -> Platform 4)
            SubjectReferenceEmbeddable railSubj = new SubjectReferenceEmbeddable();
            railSubj.setSubjectType("TRAIN"); railSubj.setSubjectIdentifier("12855"); railSubj.setOccurrenceKey("DEMO-001");
            Map<String, String> v1Attrs = Map.of("trainNumber", "12855", "platform", "2");
            String fp1 = FingerprintUtils.contentFingerprint("Train 12855", "Platform 2", "Platform 2", "10:00", "Board", "PLATFORM_CHANGE", "HIGH", v1Attrs, railSubj, exp);

            txRepo.createInitialDraft(tenantId, venueId, railAnnId, "RAILWAY", "PLATFORM_CHANGE", railSubj,
                    "Train 12855", "Platform 2", "Platform 2", "10:00", "Board", "HIGH", "en", v1Attrs, exp,
                    opActor, "idem-1", "req-1", now);

            // Idempotent retry
            var replay = txRepo.createInitialDraft(tenantId, venueId, railAnnId, "RAILWAY", "PLATFORM_CHANGE", railSubj,
                    "Train 12855", "Platform 2", "Platform 2", "10:00", "Board", "HIGH", "en", v1Attrs, exp,
                    opActor, "idem-1", "req-1", now);
            assertThat(replay.idempotentReplay()).isTrue();

            // Same key, different payload -> 409
            assertThatThrownBy(() -> txRepo.createInitialDraft(tenantId, venueId, railAnnId, "RAILWAY", "PLATFORM_CHANGE", railSubj,
                    "Train 12855", "Platform 2", "Platform 2", "10:00", "Board", "HIGH", "en", v1Attrs, exp,
                    opActor, "idem-1", "req-DIFFERENT", now)).isInstanceOf(BusinessConflictException.class);

            txRepo.submitForVerification(tenantId, venueId, railAnnId, 1, 1L, fp1, opActor, "idem-2", "req-2", now);
            txRepo.verifyVersion(tenantId, venueId, railAnnId, 1, fp1, verActor, "idem-3", "req-3", now);
            txRepo.publishInitial(tenantId, venueId, railAnnId, 1, 1L, 1L, "RAILWAY", "PLATFORM_CHANGE", "HIGH",
                    "Train 12855", "Platform 2", "Platform 2", "10:00", "Board", railSubj, v1Attrs, fp1, exp, true,
                    verActor, "idem-4", "req-4", now);

            // Allocate v2 (Platform 4) -> CURRENT still v1
            Map<String, String> v2Attrs = Map.of("trainNumber", "12855", "platform", "4");
            String fp2 = FingerprintUtils.contentFingerprint("Train 12855", "Platform 4", "Platform 4", "10:00", "Board", "PLATFORM_CHANGE", "HIGH", v2Attrs, railSubj, exp);
            txRepo.allocateVersion(tenantId, venueId, railAnnId, 2, 2L, "Train 12855", "Platform 4", "Platform 4", "10:00", "Board",
                    "PLATFORM_CHANGE", "HIGH", "en", v2Attrs, exp, opActor, "idem-5", "req-5", now);
            assertThat(publicationRepo.findCurrent(tenantId, venueId, railAnnId).orElseThrow().getPublishedVersionNumber()).isEqualTo(1);

            txRepo.submitForVerification(tenantId, venueId, railAnnId, 2, 1L, fp2, opActor, "idem-6", "req-6", now);
            txRepo.verifyVersion(tenantId, venueId, railAnnId, 2, fp2, verActor, "idem-7", "req-7", now);
            txRepo.supersedePublication(tenantId, venueId, railAnnId, 1, 2, 3L, 1L, 2L,
                    "RAILWAY", "PLATFORM_CHANGE", "HIGH", "Train 12855", "Platform 4", "Platform 4", "10:00", "Board",
                    railSubj, v2Attrs, fp2, exp, true, null, verActor, "idem-8", "req-8", now);

            assertThat(announcementRepo.findVersion(tenantId, venueId, railAnnId, 1).orElseThrow().getPublicationStatus()).isEqualTo("SUPERSEDED");
            assertThat(announcementRepo.findVersion(tenantId, venueId, railAnnId, 2).orElseThrow().getPublicationStatus()).isEqualTo("PUBLISHED");
            CurrentPublicationItem cur = publicationRepo.findCurrent(tenantId, venueId, railAnnId).orElseThrow();
            assertThat(cur.getPublishedVersionNumber()).isEqualTo(2);
            assertThat(cur.getDomainAttributes()).containsEntry("platform", "4");
            assertThat(lockRepo.findLock(tenantId, venueId, "RAILWAY", "TRAIN", "12855", "DEMO-001", "PLATFORM_CHANGE")
                    .orElseThrow().getPublicationRevision()).isEqualTo(2L);

            // Withdraw
            txRepo.withdrawPublished(tenantId, venueId, railAnnId, 2, 4L, 2L, "Departed",
                    "RAILWAY", "PLATFORM_CHANGE", railSubj, true, verActor, "idem-9", "req-9", now);
            assertThat(publicationRepo.findCurrent(tenantId, venueId, railAnnId)).isEmpty();
            assertThat(lockRepo.findLock(tenantId, venueId, "RAILWAY", "TRAIN", "12855", "DEMO-001", "PLATFORM_CHANGE")).isEmpty();

            // 2. Non-Railway Demo: Airport Gate B12
            SubjectReferenceEmbeddable airSubj = new SubjectReferenceEmbeddable();
            airSubj.setSubjectType("FLIGHT"); airSubj.setSubjectIdentifier("AI-402"); airSubj.setOccurrenceKey("2026-12-17");
            Map<String, String> airAttrs = Map.of("flight", "AI-402", "gate", "B12");
            String airFp = FingerprintUtils.contentFingerprint("Flight AI-402", "Gate B12", "Gate B12", "11:00", "Board", "GATE_CHANGE", "HIGH", airAttrs, airSubj, exp);
            txRepo.createInitialDraft(tenantId, venueId, airAnnId, "AIRPORT", "GATE_CHANGE", airSubj,
                    "Flight AI-402", "Gate B12", "Gate B12", "11:00", "Board", "HIGH", "en", airAttrs, exp,
                    opActor, "idem-a1", "req-a1", now);
            txRepo.submitForVerification(tenantId, venueId, airAnnId, 1, 1L, airFp, opActor, "idem-a2", "req-a2", now);
            txRepo.verifyVersion(tenantId, venueId, airAnnId, 1, airFp, verActor, "idem-a3", "req-a3", now);
            txRepo.publishInitial(tenantId, venueId, airAnnId, 1, 1L, 1L, "AIRPORT", "GATE_CHANGE", "HIGH",
                    "Flight AI-402", "Gate B12", "Gate B12", "11:00", "Board", airSubj, airAttrs, airFp, exp, true,
                    verActor, "idem-a4", "req-a4", now);
            assertThat(publicationRepo.findCurrent(tenantId, venueId, airAnnId).orElseThrow().getDomainAttributes()).containsEntry("gate", "B12");
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
        }
    }
}
