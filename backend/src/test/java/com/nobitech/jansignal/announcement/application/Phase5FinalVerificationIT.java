package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.CreateCorrectionCommand;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SupersedePublicationCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.lifecycle.AnnouncementLifecyclePolicy;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementTransactionRepository;
import com.nobitech.jansignal.announcement.validation.AnnouncementValidator;
import com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.application.ReconciliationDecisionService;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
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

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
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

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class Phase5FinalVerificationIT {

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;
    @Autowired
    private DynamoDbProperties properties;
    @Autowired
    private AnnouncementApplicationService appService;
    @Autowired
    private AnnouncementVerificationService verificationService;
    @Autowired
    private ReconciliationDecisionService reconciliationService;
    @Autowired
    private AnnouncementPublicationService publicationService;
    @Autowired
    private AnnouncementRepository announcementRepository;
    @Autowired
    private CurrentPublicationRepository currentPublicationRepository;
    @Autowired
    private AnnouncementTransactionRepository transactionRepository;
    @Autowired
    private SubjectLockRepository lockRepository;

    @Test
    void verifiesConcurrentSupersessionAndControlledClockExpiration() throws Exception {
        String tenantId = "p5-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String reconId = UUID.randomUUID().toString();
        ActorIdentity actor = new ActorIdentity("https://cognito.local/pool1", "op-p5");
        Instant now = Instant.now();
        Instant exp = now.plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(OperatorMembershipItem.class));
        DynamoDbTable<ReconciliationRecordItem> rTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(ReconciliationRecordItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, actor.issuer(), actor.subject());
        DynamoDbKey rKey = DynamoDbKeyFactory.reconciliationKey(tenantId, venueId, reconId);

        TenantItem t = new TenantItem();
        t.setPk(tKey.pk());
        t.setSk(tKey.sk());
        t.setTenantId(tenantId);
        t.setStatus("ACTIVE");
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk());
        v.setSk(vKey.sk());
        v.setTenantId(tenantId);
        v.setVenueId(venueId);
        v.setDomainType("UNIVERSITY");
        v.setStatus("ACTIVE");
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk());
        m.setSk(mKey.sk());
        m.setTenantId(tenantId);
        m.setStatus("ACTIVE");
        m.setMembershipRevision(1L);
        m.setRoles(Set.of("OPERATOR", "VERIFIER"));
        m.setVenueIds(Set.of(venueId));

        tTable.putItem(t);
        vTable.putItem(v);
        mTable.putItem(m);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            SubjectReference subj = new SubjectReference("EXAM", "CS101", "2026-12-17-AM", "CS101");
            Map<String, String> attrs = Map.of("courseCode", "CS101");
            AnnouncementContent c1 = new AnnouncementContent("CS101 Hall A", "Hall A", "Hall A", "10:00", "Report",
                    AnnouncementPriority.HIGH, "en", attrs, exp);
            String fp1 = FingerprintUtils.contentFingerprint(c1.title(), c1.message(), c1.location(),
                    c1.scheduledTime(), c1.requiredAction(), "SCHEDULE_UPDATE", "HIGH", attrs,
                    AnnouncementMapper.toEmbeddable(subj), exp);

            var d1 = appService.createDraft(actor,
                    new CreateDraftCommand(tenantId, venueId, AnnouncementCategory.SCHEDULE_UPDATE, subj, c1, "k-1"));
            appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, d1.announcementId(), 1, 1L, "k-2"));
            verificationService.verifyVersion(actor,
                    new VerifyVersionCommand(tenantId, venueId, d1.announcementId(), 1, fp1, "k-3"));
            publicationService.publishInitial(actor,
                    new PublishAnnouncementCommand(tenantId, venueId, d1.announcementId(), 1, 1L, "k-4"));

            // Create & verify v2 and v3
            AnnouncementContent c2 = new AnnouncementContent("CS101 Hall B", "Hall B", "Hall B", "10:00", "Report",
                    AnnouncementPriority.HIGH, "en", attrs, exp);
            String fp2 = FingerprintUtils.contentFingerprint(c2.title(), c2.message(), c2.location(),
                    c2.scheduledTime(), c2.requiredAction(), "SCHEDULE_UPDATE", "HIGH", attrs,
                    AnnouncementMapper.toEmbeddable(subj), exp);
            appService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, d1.announcementId(), 2L, c2, "k-5"));
            appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, d1.announcementId(), 2, 1L, "k-6"));
            verificationService.verifyVersion(actor,
                    new VerifyVersionCommand(tenantId, venueId, d1.announcementId(), 2, fp2, "k-7"));

            AnnouncementContent c3 = new AnnouncementContent("CS101 Hall C", "Hall C", "Hall C", "10:00", "Report",
                    AnnouncementPriority.HIGH, "en", attrs, exp);
            String fp3 = FingerprintUtils.contentFingerprint(c3.title(), c3.message(), c3.location(),
                    c3.scheduledTime(), c3.requiredAction(), "SCHEDULE_UPDATE", "HIGH", attrs,
                    AnnouncementMapper.toEmbeddable(subj), exp);
            appService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, d1.announcementId(), 3L, c3, "k-8"));
            appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, d1.announcementId(), 3, 1L, "k-9"));
            verificationService.verifyVersion(actor,
                    new VerifyVersionCommand(tenantId, venueId, d1.announcementId(), 3, fp3, "k-10"));

            ReconciliationRecordItem rec = new ReconciliationRecordItem();
            rec.setPk(rKey.pk());
            rec.setSk(rKey.sk());
            rec.setReconciliationId(reconId);
            rec.setTenantId(tenantId);
            rec.setVenueId(venueId);
            rec.setStatus("PENDING");
            rTable.putItem(rec);
            reconciliationService.resolveConflict(actor, tenantId, venueId, reconId, "APPROVE_SUPERSESSION", d1.announcementId(), 2, 1L, "k-11");

            // Simultaneous supersession race on expectedAggregateRevision=4,
            // expectedPublicationRevision=1
            CountDownLatch latch = new CountDownLatch(1);
            Callable<Boolean> sup2 = () -> {
                latch.await(5, TimeUnit.SECONDS);
                try {
                    publicationService.supersedePublication(actor, new SupersedePublicationCommand(tenantId, venueId,
                            d1.announcementId(), 2, 4L, 1L, reconId, "k-s2"));
                    return true;
                } catch (BusinessConflictException e) {
                    return false;
                }
            };
            Callable<Boolean> sup3 = () -> {
                latch.await(5, TimeUnit.SECONDS);
                try {
                    publicationService.supersedePublication(actor, new SupersedePublicationCommand(tenantId, venueId,
                            d1.announcementId(), 3, 4L, 1L, reconId, "k-s3"));
                    return true;
                } catch (BusinessConflictException e) {
                    return false;
                }
            };
            Future<Boolean> f2 = pool.submit(sup2);
            Future<Boolean> f3 = pool.submit(sup3);
            latch.countDown();
            assertThat(List.of(f2.get(10, TimeUnit.SECONDS), f3.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);

            // Controlled Clock expiration at exact expiresAt
            AnnouncementExpirationService fixedExpService = new AnnouncementExpirationService(
                    announcementRepository, currentPublicationRepository, transactionRepository,
                    new DomainPolicyRegistry(), new AnnouncementLifecyclePolicy(new AnnouncementValidator()),
                    Clock.fixed(exp, ZoneOffset.UTC));

            var expRes = fixedExpService.expirePublished(tenantId, venueId, d1.announcementId(), 2L);
            assertThat(expRes.publicationStatus()).isEqualTo(PublicationStatus.EXPIRED);
            assertThat(currentPublicationRepository.findCurrent(tenantId, venueId, d1.announcementId())).isEmpty();
            assertThat(lockRepository.findLock(tenantId, venueId, "UNIVERSITY", "EXAM", "CS101", "2026-12-17-AM",
                    "SCHEDULE_UPDATE")).isEmpty();
        } finally {
            pool.shutdownNow();
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
            rTable.deleteItem(Key.builder().partitionValue(rKey.pk()).sortValue(rKey.sk()).build());
        }
    }
}
