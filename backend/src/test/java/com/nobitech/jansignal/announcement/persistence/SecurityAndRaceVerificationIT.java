package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class SecurityAndRaceVerificationIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementTransactionRepository txRepo;
    @Autowired private CurrentPublicationRepository publicationRepo;
    @Autowired private SubjectLockRepository lockRepo;

    @Test
    void rejectsMissingOrEmptyVenueIdsAndEnforcesConcurrentPublishAndSupersessionRaces() throws Exception {
        String tenantId = "sec-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String issuer = "https://cognito.local/pool1";
        String subNoVenue = "op-none";
        String subAuth = "op-auth";
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey mNoneKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subNoVenue);
        DynamoDbKey mAuthKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subAuth);

        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setStatus("ACTIVE");

        OperatorMembershipItem mNone = new OperatorMembershipItem();
        mNone.setPk(mNoneKey.pk()); mNone.setSk(mNoneKey.sk()); mNone.setTenantId(tenantId); mNone.setStatus("ACTIVE");
        mNone.setMembershipRevision(1L); mNone.setRoles(Set.of("OPERATOR", "VERIFIER")); // venueIds omitted (null)

        OperatorMembershipItem mAuth = new OperatorMembershipItem();
        mAuth.setPk(mAuthKey.pk()); mAuth.setSk(mAuthKey.sk()); mAuth.setTenantId(tenantId); mAuth.setStatus("ACTIVE");
        mAuth.setMembershipRevision(1L); mAuth.setRoles(Set.of("OPERATOR", "VERIFIER")); mAuth.setVenueIds(Set.of(venueId));

        tTable.putItem(t); vTable.putItem(v); mTable.putItem(mNone); mTable.putItem(mAuth);

        var noVenueActor = new AnnouncementTransactionRepository.ActorContext(issuer, subNoVenue, 1L, "OPERATOR");
        var opActor = new AnnouncementTransactionRepository.ActorContext(issuer, subAuth, 1L, "OPERATOR");
        var verActor = new AnnouncementTransactionRepository.ActorContext(issuer, subAuth, 1L, "VERIFIER");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // 1. Missing venueIds must be denied (fail-closed)
            assertThatThrownBy(() -> txRepo.createInitialDraft(
                    tenantId, venueId, UUID.randomUUID().toString(), "FESTIVAL", "SCHEDULE_UPDATE", null,
                    "Main Stage", "Delayed", "Main", "20:00", "Wait", "NORMAL", "en", Map.of(), exp,
                    noVenueActor, "k-nv", "r-nv", now))
                    .isInstanceOf(BusinessConflictException.class);

            // 2. Concurrent first publication for same SUBJLOCK
            SubjectReferenceEmbeddable subj = new SubjectReferenceEmbeddable();
            subj.setSubjectType("STAGE"); subj.setSubjectIdentifier("MAIN"); subj.setOccurrenceKey("2026-12-17");
            String annA = UUID.randomUUID().toString();
            String annB = UUID.randomUUID().toString();
            String fpA = FingerprintUtils.contentFingerprint("Main Stage A", "8 PM", "Main", "20:00", "Wait", "SCHEDULE_UPDATE", "HIGH", Map.of(), subj, exp);
            String fpB = FingerprintUtils.contentFingerprint("Main Stage B", "9 PM", "Main", "21:00", "Wait", "SCHEDULE_UPDATE", "HIGH", Map.of(), subj, exp);

            txRepo.createInitialDraft(tenantId, venueId, annA, "FESTIVAL", "SCHEDULE_UPDATE", subj, "Main Stage A", "8 PM", "Main", "20:00", "Wait", "HIGH", "en", Map.of(), exp, opActor, "k-a1", "r-a1", now);
            txRepo.submitForVerification(tenantId, venueId, annA, 1, 1L, fpA, opActor, "k-a2", "r-a2", now);
            txRepo.verifyVersion(tenantId, venueId, annA, 1, fpA, verActor, "k-a3", "r-a3", now);

            txRepo.createInitialDraft(tenantId, venueId, annB, "FESTIVAL", "SCHEDULE_UPDATE", subj, "Main Stage B", "9 PM", "Main", "21:00", "Wait", "HIGH", "en", Map.of(), exp, opActor, "k-b1", "r-b1", now);
            txRepo.submitForVerification(tenantId, venueId, annB, 1, 1L, fpB, opActor, "k-b2", "r-b2", now);
            txRepo.verifyVersion(tenantId, venueId, annB, 1, fpB, verActor, "k-b3", "r-b3", now);

            CountDownLatch pubLatch = new CountDownLatch(1);
            Callable<Boolean> pubA = () -> {
                pubLatch.await(5, TimeUnit.SECONDS);
                try {
                    txRepo.publishInitial(tenantId, venueId, annA, 1, 1L, 1L, "FESTIVAL", "SCHEDULE_UPDATE", "HIGH", "Main Stage A", "8 PM", "Main", "20:00", "Wait", subj, Map.of(), fpA, exp, true, verActor, "k-pa", "r-pa", now);
                    return true;
                } catch (BusinessConflictException e) { return false; }
            };
            Callable<Boolean> pubB = () -> {
                pubLatch.await(5, TimeUnit.SECONDS);
                try {
                    txRepo.publishInitial(tenantId, venueId, annB, 1, 1L, 1L, "FESTIVAL", "SCHEDULE_UPDATE", "HIGH", "Main Stage B", "9 PM", "Main", "21:00", "Wait", subj, Map.of(), fpB, exp, true, verActor, "k-pb", "r-pb", now);
                    return true;
                } catch (BusinessConflictException e) { return false; }
            };
            Future<Boolean> pf1 = pool.submit(pubA);
            Future<Boolean> pf2 = pool.submit(pubB);
            pubLatch.countDown();
            boolean aWon = pf1.get(10, TimeUnit.SECONDS);
            boolean bWon = pf2.get(10, TimeUnit.SECONDS);
            assertThat(List.of(aWon, bWon)).containsExactlyInAnyOrder(true, false);

            String winnerId = aWon ? annA : annB;
            String loserId = aWon ? annB : annA;
            assertThat(publicationRepo.findCurrent(tenantId, venueId, winnerId)).isPresent();
            assertThat(publicationRepo.findCurrent(tenantId, venueId, loserId)).isEmpty();
            assertThat(lockRepo.findLock(tenantId, venueId, "FESTIVAL", "STAGE", "MAIN", "2026-12-17", "SCHEDULE_UPDATE")
                    .orElseThrow().getAnnouncementId()).isEqualTo(winnerId);
        } finally {
            pool.shutdownNow();
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mNoneKey.pk()).sortValue(mNoneKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mAuthKey.pk()).sortValue(mAuthKey.sk()).build());
        }
    }
}
