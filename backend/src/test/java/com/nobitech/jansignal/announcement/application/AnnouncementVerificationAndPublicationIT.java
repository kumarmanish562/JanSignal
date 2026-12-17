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
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.reconciliation.application.ReconciliationDecisionService;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockRepository;
import com.nobitech.jansignal.venue.persistence.PublicVenueLookupItem;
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

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class AnnouncementVerificationAndPublicationIT {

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
    private PublicAnnouncementService publicService;
    @Autowired
    private SubjectLockRepository lockRepository;

    @Test
    void executesFullRailwayVerificationPublicationSupersessionAndPublicQrFlow() {
        String tenantId = "e2e-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        String qrSlug = "qr-" + UUID.randomUUID().toString().substring(0, 8);
        String reconId = UUID.randomUUID().toString();
        ActorIdentity actor = new ActorIdentity("https://cognito.local/pool1", "op-e2e");
        Instant exp = Instant.now().plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<PublicVenueLookupItem> lTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(PublicVenueLookupItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(OperatorMembershipItem.class));
        DynamoDbTable<ReconciliationRecordItem> rTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(ReconciliationRecordItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey lKey = DynamoDbKeyFactory.publicVenueLookupKey(qrSlug);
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
        v.setDomainType("RAILWAY");
        v.setStatus("ACTIVE");
        PublicVenueLookupItem l = new PublicVenueLookupItem();
        l.setPk(lKey.pk());
        l.setSk(lKey.sk());
        l.setTenantId(tenantId);
        l.setVenueId(venueId);
        l.setQrOrSlug(qrSlug);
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
        lTable.putItem(l);
        mTable.putItem(m);

        try {
            SubjectReference subj = new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855");
            Map<String, String> v1Attrs = Map.of("trainNumber", "12855", "platform", "2");
            AnnouncementContent c1 = new AnnouncementContent("Train 12855", "Platform 2", "Platform 2", "10:00",
                    "Board", AnnouncementPriority.HIGH, "en", v1Attrs, exp);
            String fp1 = FingerprintUtils.contentFingerprint(c1.title(), c1.message(), c1.location(),
                    c1.scheduledTime(), c1.requiredAction(), "PLATFORM_CHANGE", "HIGH", v1Attrs,
                    AnnouncementMapper.toEmbeddable(subj), exp);

            var d1 = appService.createDraft(actor,
                    new CreateDraftCommand(tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, subj, c1, "k-1"));
            appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, d1.announcementId(), 1, 1L, "k-2"));
            var ver1 = verificationService.verifyVersion(actor,
                    new VerifyVersionCommand(tenantId, venueId, d1.announcementId(), 1, fp1, "k-3"));
            assertThat(ver1.verificationStatus()).isEqualTo(VerificationStatus.VERIFIED);

            var pub1 = publicationService.publishInitial(actor,
                    new PublishAnnouncementCommand(tenantId, venueId, d1.announcementId(), 1, 1L, "k-4"));
            assertThat(pub1.publicationStatus()).isEqualTo(PublicationStatus.PUBLISHED);

            List<CurrentPublication> feed1 = publicService.getPublicFeedByQr(qrSlug, 10);
            assertThat(feed1).hasSize(1);
            assertThat(feed1.getFirst().content().domainAttributes()).containsEntry("platform", "2");

            // Create & verify v2 (Platform 4)
            Map<String, String> v2Attrs = Map.of("trainNumber", "12855", "platform", "4");
            AnnouncementContent c2 = new AnnouncementContent("Train 12855", "Platform 4", "Platform 4", "10:00",
                    "Board", AnnouncementPriority.HIGH, "en", v2Attrs, exp);
            String fp2 = FingerprintUtils.contentFingerprint(c2.title(), c2.message(), c2.location(),
                    c2.scheduledTime(), c2.requiredAction(), "PLATFORM_CHANGE", "HIGH", v2Attrs,
                    AnnouncementMapper.toEmbeddable(subj), exp);

            appService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, d1.announcementId(), 2L, c2, "k-5"));
            appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, d1.announcementId(), 2, 1L, "k-6"));
            verificationService.verifyVersion(actor,
                    new VerifyVersionCommand(tenantId, venueId, d1.announcementId(), 2, fp2, "k-7"));

            // Public feed still shows Platform 2 before supersession
            assertThat(publicService.getCurrentPublication(tenantId, venueId, d1.announcementId()).content()
                    .domainAttributes()).containsEntry("platform", "2");

            // Record reconciliation decision & supersede
            ReconciliationRecordItem rec = new ReconciliationRecordItem();
            rec.setPk(rKey.pk());
            rec.setSk(rKey.sk());
            rec.setReconciliationId(reconId);
            rec.setTenantId(tenantId);
            rec.setVenueId(venueId);
            rec.setStatus("PENDING");
            rTable.putItem(rec);

            reconciliationService.resolveConflict(actor, tenantId, venueId, reconId, "APPROVE_SUPERSESSION", d1.announcementId(), 2, 1L, "k-8");
            publicationService.supersedePublication(actor,
                    new SupersedePublicationCommand(tenantId, venueId, d1.announcementId(), 2, 3L, 1L, reconId, "k-9"));

            CurrentPublication live = publicService.getCurrentPublication(tenantId, venueId, d1.announcementId());
            assertThat(live.publishedVersionNumber()).isEqualTo(2);
            assertThat(live.content().domainAttributes()).containsEntry("platform", "4");
            assertThat(appService.getVersion(actor, tenantId, venueId, d1.announcementId(), 1).publicationStatus())
                    .isEqualTo(PublicationStatus.SUPERSEDED);
            assertThat(lockRepository
                    .findLock(tenantId, venueId, "RAILWAY", "TRAIN", "12855", "DEMO-001", "PLATFORM_CHANGE")
                    .orElseThrow().getPublicationRevision()).isEqualTo(2L);
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            lTable.deleteItem(Key.builder().partitionValue(lKey.pk()).sortValue(lKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
            rTable.deleteItem(Key.builder().partitionValue(rKey.pk()).sortValue(rKey.sk()).build());
        }
    }
}
