package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.SubjectReferenceEmbeddable;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRepository;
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
class ComprehensiveDynamoDbIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementTransactionRepository txRepo;
    @Autowired private AnnouncementRepository announcementRepo;
    @Autowired private CurrentPublicationRepository publicationRepo;
    @Autowired private ReconciliationRepository reconRepo;

    @Test
    void enforcesConcurrentEditsAllocationsSubjLockRacesVenueScopeAndConflictResolution() throws Exception {
        String tenantId = "cmp-" + UUID.randomUUID().toString().substring(0, 8);
        String venueA = "va-" + UUID.randomUUID().toString().substring(0, 8);
        String venueB = "vb-" + UUID.randomUUID().toString().substring(0, 8);
        String issuer = "https://cognito.local/pool1";
        String subject = "op-cmp";
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));
        DynamoDbTable<ReconciliationRecordItem> rTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(ReconciliationRecordItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vaKey = DynamoDbKeyFactory.venueKey(tenantId, venueA);
        DynamoDbKey vbKey = DynamoDbKeyFactory.venueKey(tenantId, venueB);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        String reconId = UUID.randomUUID().toString();
        DynamoDbKey rKey = DynamoDbKeyFactory.reconciliationKey(tenantId, venueA, reconId);

        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        VenueItem va = new VenueItem(); va.setPk(vaKey.pk()); va.setSk(vaKey.sk()); va.setTenantId(tenantId); va.setVenueId(venueA); va.setStatus("ACTIVE");
        VenueItem vb = new VenueItem(); vb.setPk(vbKey.pk()); vb.setSk(vbKey.sk()); vb.setTenantId(tenantId); vb.setVenueId(venueB); vb.setStatus("ACTIVE");
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueA));

        tTable.putItem(t); vTable.putItem(va); vTable.putItem(vb); mTable.putItem(m);

        var opActor = new AnnouncementTransactionRepository.ActorContext(issuer, subject, 1L, "OPERATOR");
        var verActor = new AnnouncementTransactionRepository.ActorContext(issuer, subject, 1L, "VERIFIER");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // 1. Venue assignment enforcement: operator assigned only to venueA cannot mutate venueB
            assertThatThrownBy(() -> txRepo.createInitialDraft(
                    tenantId, venueB, UUID.randomUUID().toString(), "HOSPITAL", "DELAY", null,
                    "OPD", "Delay", "Room 1", "10:00", "Wait", "NORMAL", "en", Map.of(), exp,
                    opActor, "k-vb", "r-vb", now))
                    .isInstanceOf(BusinessConflictException.class);

            // 2. Concurrent draft editing (same draftRevision = 1)
            String ann1 = UUID.randomUUID().toString();
            txRepo.createInitialDraft(tenantId, venueA, ann1, "HOSPITAL", "DELAY", null,
                    "OPD", "Initial", "Room 1", "10:00", "Wait", "NORMAL", "en", Map.of(), exp,
                    opActor, "k-d1", "r-d1", now);

            CountDownLatch editLatch = new CountDownLatch(1);
            Callable<Boolean> editTask1 = () -> {
                editLatch.await(5, TimeUnit.SECONDS);
                try {
                    txRepo.editDraft(tenantId, venueA, ann1, 1, 1L, "OPD", "Edit 1", "Room 2", "10:00", "Wait", "NORMAL", Map.of(), exp, opActor, "k-e1", "r-e1", now);
                    return true;
                } catch (BusinessConflictException e) { return false; }
            };
            Callable<Boolean> editTask2 = () -> {
                editLatch.await(5, TimeUnit.SECONDS);
                try {
                    txRepo.editDraft(tenantId, venueA, ann1, 1, 1L, "OPD", "Edit 2", "Room 3", "10:00", "Wait", "NORMAL", Map.of(), exp, opActor, "k-e2", "r-e2", now);
                    return true;
                } catch (BusinessConflictException e) { return false; }
            };
            Future<Boolean> f1 = pool.submit(editTask1);
            Future<Boolean> f2 = pool.submit(editTask2);
            editLatch.countDown();
            assertThat(List.of(f1.get(10, TimeUnit.SECONDS), f2.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);

            // 3. Concurrent version allocation (same aggregateRevision = 1)
            CountDownLatch allocLatch = new CountDownLatch(1);
            Callable<Boolean> alloc1 = () -> {
                allocLatch.await(5, TimeUnit.SECONDS);
                try {
                    txRepo.allocateVersion(tenantId, venueA, ann1, 2, 1L, "OPD", "V2-A", "Room 2", "10:00", "Wait", "DELAY", "NORMAL", "en", Map.of(), exp, opActor, "k-a1", "r-a1", now);
                    return true;
                } catch (BusinessConflictException e) { return false; }
            };
            Callable<Boolean> alloc2 = () -> {
                allocLatch.await(5, TimeUnit.SECONDS);
                try {
                    txRepo.allocateVersion(tenantId, venueA, ann1, 2, 1L, "OPD", "V2-B", "Room 3", "10:00", "Wait", "DELAY", "NORMAL", "en", Map.of(), exp, opActor, "k-a2", "r-a2", now);
                    return true;
                } catch (BusinessConflictException e) { return false; }
            };
            Future<Boolean> af1 = pool.submit(alloc1);
            Future<Boolean> af2 = pool.submit(alloc2);
            allocLatch.countDown();
            assertThat(List.of(af1.get(10, TimeUnit.SECONDS), af2.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);

            // 4. Draft withdrawal
            txRepo.withdrawDraft(tenantId, venueA, ann1, 2, 1L, "No longer needed", opActor, "k-wd", "r-wd", now);
            assertThat(announcementRepo.findVersion(tenantId, venueA, ann1, 2).orElseThrow().getVerificationStatus()).isEqualTo("WITHDRAWN");

            // 5. Conflict resolution
            ReconciliationRecordItem rec = new ReconciliationRecordItem();
            rec.setPk(rKey.pk()); rec.setSk(rKey.sk()); rec.setReconciliationId(reconId);
            rec.setTenantId(tenantId); rec.setVenueId(venueA); rec.setStatus("PENDING");
            rTable.putItem(rec);
            txRepo.resolveConflict(tenantId, venueA, reconId, "APPROVE_SUPERSESSION", ann1, 2, 1L, verActor, "k-rc", "r-rc", now);
            assertThat(reconRepo.findById(tenantId, venueA, reconId).orElseThrow().getStatus()).isEqualTo("RESOLVED");

            // 6. Expiration race: stale expirePublished cannot delete newer publication
            SubjectReferenceEmbeddable subj = new SubjectReferenceEmbeddable();
            subj.setSubjectType("CLINIC"); subj.setSubjectIdentifier("ORTHO"); subj.setOccurrenceKey("2026-12-17");
            String ann2 = UUID.randomUUID().toString();
            String fp1 = FingerprintUtils.contentFingerprint("Ortho", "Room 1", "Room 1", "10:00", "Wait", "DELAY", "HIGH", Map.of(), subj, exp);
            txRepo.createInitialDraft(tenantId, venueA, ann2, "HOSPITAL", "DELAY", subj, "Ortho", "Room 1", "Room 1", "10:00", "Wait", "HIGH", "en", Map.of(), exp, opActor, "k-c1", "r-c1", now);
            txRepo.submitForVerification(tenantId, venueA, ann2, 1, 1L, fp1, opActor, "k-s1", "r-s1", now);
            txRepo.verifyVersion(tenantId, venueA, ann2, 1, fp1, verActor, "k-v1", "r-v1", now);
            txRepo.publishInitial(tenantId, venueA, ann2, 1, 1L, 1L, "HOSPITAL", "DELAY", "HIGH", "Ortho", "Room 1", "Room 1", "10:00", "Wait", subj, Map.of(), fp1, exp, true, verActor, "k-p1", "r-p1", now);

            // Stale expiration for pubRevision=1 at future time, after we already have pubRevision=1 but expiresAt > now
            assertThatThrownBy(() -> txRepo.expirePublished(tenantId, venueA, ann2, 1, 2L, 1L, "HOSPITAL", "DELAY", subj, true, now))
                    .isInstanceOf(BusinessConflictException.class);
            assertThat(publicationRepo.findCurrent(tenantId, venueA, ann2)).isPresent();
        } finally {
            pool.shutdownNow();
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vaKey.pk()).sortValue(vaKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vbKey.pk()).sortValue(vbKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
            rTable.deleteItem(Key.builder().partitionValue(rKey.pk()).sortValue(rKey.sk()).build());
        }
    }
}
