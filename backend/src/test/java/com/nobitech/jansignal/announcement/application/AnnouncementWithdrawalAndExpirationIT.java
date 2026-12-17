package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.CreateCorrectionCommand;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.application.command.WithdrawDraftCommand;
import com.nobitech.jansignal.announcement.application.command.WithdrawPublicationCommand;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("dynamodb-local")
@SpringBootTest
@ActiveProfiles("local")
class AnnouncementWithdrawalAndExpirationIT {

    @Autowired
    private DynamoDbEnhancedClient enhancedClient;
    @Autowired
    private DynamoDbProperties properties;
    @Autowired
    private AnnouncementApplicationService appService;
    @Autowired
    private AnnouncementVerificationService verificationService;
    @Autowired
    private AnnouncementPublicationService publicationService;
    @Autowired
    private AnnouncementWithdrawalService withdrawalService;
    @Autowired
    private AnnouncementExpirationService expirationService;
    @Autowired
    private CurrentPublicationRepository publicationRepository;
    @Autowired
    private SubjectLockRepository lockRepository;

    @Test
    void executesDraftWithdrawalPublishedWithdrawalAndStaleExpirationProtection() {
        String tenantId = "wdr-" + UUID.randomUUID().toString().substring(0, 8);
        String venueId = "v-" + UUID.randomUUID().toString().substring(0, 8);
        ActorIdentity actor = new ActorIdentity("https://cognito.local/pool1", "op-wdr");
        Instant exp = Instant.now().plusSeconds(3600);

        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(),
                TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, actor.issuer(), actor.subject());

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
        v.setDomainType("AIRPORT");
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

        try {
            SubjectReference subj = new SubjectReference("FLIGHT", "AI-402", "2026-12-17", "AI-402");
            Map<String, String> attrs = Map.of("flight", "AI-402", "gate", "B12");
            AnnouncementContent c1 = new AnnouncementContent("Gate B12", "Boarding at B12", "Gate B12", "11:00",
                    "Board", AnnouncementPriority.HIGH, "en", attrs, exp);
            String fp1 = FingerprintUtils.contentFingerprint(c1.title(), c1.message(), c1.location(),
                    c1.scheduledTime(), c1.requiredAction(), "GATE_CHANGE", "HIGH", attrs,
                    AnnouncementMapper.toEmbeddable(subj), exp);

            var d1 = appService.createDraft(actor,
                    new CreateDraftCommand(tenantId, venueId, AnnouncementCategory.GATE_CHANGE, subj, c1, "k-1"));
            appService.submitForVerification(actor,
                    new SubmitAnnouncementCommand(tenantId, venueId, d1.announcementId(), 1, 1L, "k-2"));
            verificationService.verifyVersion(actor,
                    new VerifyVersionCommand(tenantId, venueId, d1.announcementId(), 1, fp1, "k-3"));
            publicationService.publishInitial(actor,
                    new PublishAnnouncementCommand(tenantId, venueId, d1.announcementId(), 1, 1L, "k-4"));

            // Scenario A: Draft withdrawal of v2 preserves v1 and CURRENT
            appService.createCorrection(actor,
                    new CreateCorrectionCommand(tenantId, venueId, d1.announcementId(), 2L, c1, "k-5"));
            var wdDraft = withdrawalService.withdrawDraft(actor,
                    new WithdrawDraftCommand(tenantId, venueId, d1.announcementId(), 2, 1L, "Duplicate draft", "k-6"));
            assertThat(wdDraft.verificationStatus()).isEqualTo(VerificationStatus.WITHDRAWN);
            assertThat(publicationRepository.findCurrent(tenantId, venueId, d1.announcementId())).isPresent();

            // Expiration before deadline rejected
            assertThatThrownBy(() -> expirationService.expirePublished(tenantId, venueId, d1.announcementId(), 1L))
                    .isInstanceOf(BusinessConflictException.class);

            // Scenario B: Published withdrawal removes CURRENT and releases SUBJLOCK
            var wdPub = withdrawalService.withdrawPublished(actor, new WithdrawPublicationCommand(tenantId, venueId,
                    d1.announcementId(), 1, 3L, 1L, "Flight departed", "k-7"));
            assertThat(wdPub.publicationStatus()).isEqualTo(PublicationStatus.WITHDRAWN);
            assertThat(publicationRepository.findCurrent(tenantId, venueId, d1.announcementId())).isEmpty();
            assertThat(lockRepository.findLock(tenantId, venueId, "AIRPORT", "FLIGHT", "AI-402", "2026-12-17",
                    "GATE_CHANGE")).isEmpty();
            assertThat(appService.getVersion(actor, tenantId, venueId, d1.announcementId(), 1).publicationStatus())
                    .isEqualTo(PublicationStatus.WITHDRAWN);
        } finally {
            tTable.deleteItem(Key.builder().partitionValue(tKey.pk()).sortValue(tKey.sk()).build());
            vTable.deleteItem(Key.builder().partitionValue(vKey.pk()).sortValue(vKey.sk()).build());
            mTable.deleteItem(Key.builder().partitionValue(mKey.pk()).sortValue(mKey.sk()).build());
        }
    }
}
