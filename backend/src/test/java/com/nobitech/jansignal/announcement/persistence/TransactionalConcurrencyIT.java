package com.nobitech.jansignal.announcement.persistence;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementPublicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
import com.nobitech.jansignal.announcement.application.command.CreateCorrectionCommand;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.EditDraftCommand;
import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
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

@SpringBootTest
@ActiveProfiles("local")
@Tag("dynamodb-local")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.dynamodb.endpoint=http://localhost:8000",
        "jansignal.dynamodb.table-name=jansignal-local-core",
        "jansignal.dynamodb.region=ap-south-1"
})
class TransactionalConcurrencyIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private AnnouncementPublicationService publicationService;
    @Autowired private CurrentPublicationRepository publicationRepository;

    @Test
    void concurrentDraftEditsAllowExactlyOneWinner() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-cc-" + suffix;
        String venueId = "v-cc-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-cc-" + suffix);
        setupTenantVenueMember(tenantId, venueId, actor.issuer(), actor.subject());

        SubjectReference ref = new SubjectReference("TRAIN", "12855", "CC-" + suffix, "Train 12855");
        AnnouncementContent initial = content("Initial", "Platform 2", "2");
        var created = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, ref, initial, "cc-c-" + suffix));

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> edit1 = () -> runBarrier(ready, start, () -> applicationService.editDraft(actor,
                    new EditDraftCommand(tenantId, venueId, created.announcementId(), 1, 1L,
                            content("Edit 1", "Platform 3", "3"), "cc-e1-" + suffix)));
            Callable<Boolean> edit2 = () -> runBarrier(ready, start, () -> applicationService.editDraft(actor,
                    new EditDraftCommand(tenantId, venueId, created.announcementId(), 1, 1L,
                            content("Edit 2", "Platform 4", "4"), "cc-e2-" + suffix)));

            Future<Boolean> f1 = pool.submit(edit1);
            Future<Boolean> f2 = pool.submit(edit2);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int successes = (f1.get(10, TimeUnit.SECONDS) ? 1 : 0) + (f2.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void concurrentCorrectionCreationAllowsExactlyOneWinner() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-cr-" + suffix;
        String venueId = "v-cr-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-cr-" + suffix);
        setupTenantVenueMember(tenantId, venueId, actor.issuer(), actor.subject());

        SubjectReference ref = new SubjectReference("TRAIN", "12855", "CR-" + suffix, "Train 12855");
        var created = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, ref, content("Init", "Platform 2", "2"), "cr-c-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "cr-s-" + suffix));
        var ver1 = applicationService.getVersion(actor, tenantId, venueId, created.announcementId(), 1);
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, created.announcementId(), 1, ver1.contentFingerprint(), "cr-v-" + suffix));
        publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "cr-p-" + suffix));

        var meta = applicationService.getAnnouncement(actor, tenantId, venueId, created.announcementId());
        long aggRev = meta.aggregateRevision();

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> corr1 = () -> runBarrier(ready, start, () -> applicationService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, created.announcementId(), aggRev,
                            content("Corr 1", "Platform 4", "4"), "cr-k1-" + suffix)));
            Callable<Boolean> corr2 = () -> runBarrier(ready, start, () -> applicationService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, created.announcementId(), aggRev,
                            content("Corr 2", "Platform 5", "5"), "cr-k2-" + suffix)));

            Future<Boolean> f1 = pool.submit(corr1);
            Future<Boolean> f2 = pool.submit(corr2);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int successes = (f1.get(10, TimeUnit.SECONDS) ? 1 : 0) + (f2.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void competingSubjectOwnershipAllowsExactlyOneAuthoritativePublication() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-so-" + suffix;
        String venueId = "v-so-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-so-" + suffix);
        setupTenantVenueMember(tenantId, venueId, actor.issuer(), actor.subject());

        SubjectReference sameSubject = new SubjectReference("TRAIN", "12855", "SO-" + suffix, "Train 12855");
        var a1 = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, sameSubject, content("A1", "Platform 2", "2"), "so-c1-" + suffix));
        var a2 = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, sameSubject, content("A2", "Platform 4", "4"), "so-c2-" + suffix));

        for (String annId : List.of(a1.announcementId(), a2.announcementId())) {
            applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                    tenantId, venueId, annId, 1, 1L, "so-s-" + annId));
            var v = applicationService.getVersion(actor, tenantId, venueId, annId, 1);
            verificationService.verifyVersion(actor, new VerifyVersionCommand(
                    tenantId, venueId, annId, 1, v.contentFingerprint(), "so-v-" + annId));
        }

        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Boolean> pub1 = () -> runBarrier(ready, start, () -> publicationService.publishInitial(actor,
                    new PublishAnnouncementCommand(tenantId, venueId, a1.announcementId(), 1, 1L, "so-p1-" + suffix)));
            Callable<Boolean> pub2 = () -> runBarrier(ready, start, () -> publicationService.publishInitial(actor,
                    new PublishAnnouncementCommand(tenantId, venueId, a2.announcementId(), 1, 1L, "so-p2-" + suffix)));

            Future<Boolean> f1 = pool.submit(pub1);
            Future<Boolean> f2 = pool.submit(pub2);
            assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            start.countDown();

            int successes = (f1.get(10, TimeUnit.SECONDS) ? 1 : 0) + (f2.get(10, TimeUnit.SECONDS) ? 1 : 0);
            assertThat(successes).isEqualTo(1);

            boolean p1Present = publicationRepository.findCurrent(tenantId, venueId, a1.announcementId()).isPresent();
            boolean p2Present = publicationRepository.findCurrent(tenantId, venueId, a2.announcementId()).isPresent();
            assertThat(p1Present ^ p2Present).isTrue();
        } finally {
            pool.shutdownNow();
        }
    }

    private static boolean runBarrier(CountDownLatch ready, CountDownLatch start, Runnable action) throws Exception {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        try {
            action.run();
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static AnnouncementContent content(String title, String location, String platform) {
        return new AnnouncementContent(
                title, "Train 12855 " + location, location, null, "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of("trainNumber", "12855", "platform", platform),
                Instant.now().plusSeconds(3600));
    }

    private void setupTenantVenueMember(String tenantId, String venueId, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem();
        t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId);
        t.setName("Concurrency Tenant"); t.setStatus("ACTIVE"); t.setRevision(1L);
        t.setCreatedAt(Instant.now()); t.setUpdatedAt(Instant.now());
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId);
        v.setName("Concurrency Venue"); v.setDomainType("RAILWAY"); v.setTimezone("Asia/Kolkata");
        v.setDefaultLanguage("en"); v.setSupportedLanguages(List.of("en")); v.setQrOrSlug("qr-" + venueId);
        v.setStatus("ACTIVE"); v.setRevision(1L); v.setCreatedAt(Instant.now()); v.setUpdatedAt(Instant.now());
        vTable.putItem(v);

        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk());
        m.setGsi2Pk("USER#" + DynamoDbKeyFactory.validateIssuer(issuer) + "#" + subject);
        m.setGsi2Sk("TENANT#" + tenantId);
        m.setTenantId(tenantId); m.setIssuer(issuer); m.setSubject(subject);
        m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));
        m.setStatus("ACTIVE"); m.setMembershipRevision(1L);
        m.setCreatedAt(Instant.now()); m.setUpdatedAt(Instant.now());
        mTable.putItem(m);
    }
}
