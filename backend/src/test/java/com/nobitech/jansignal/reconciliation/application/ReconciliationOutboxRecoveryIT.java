package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationWorkStatus;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationWorkRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("local")
@Tag("dynamodb-local")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000",
        "jansignal.dynamodb.table-name=jansignal-local-core",
        "jansignal.dynamodb.region=ap-south-1"
})
class ReconciliationOutboxRecoveryIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private ReconciliationWorkRepository workRepository;
    @Autowired private ReconciliationWorkRecoveryService recoveryService;

    @Test
    void atomicVerificationCreatesWorkItemAndFailedVerificationLeavesNoOrphanedWork() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-ob-" + suffix;
        String venueId = "v-ob-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-ob-" + suffix);
        setupTenantVenueMember(tenantId, venueId, actor.issuer(), actor.subject());

        SubjectReference ref = new SubjectReference("TRAIN", "12855", "OB-" + suffix, "Train 12855");
        AnnouncementContent content = new AnnouncementContent(
                "Platform info", "Train 12855 Platform 2", "Platform 2", null, "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of("trainNumber", "12855", "platform", "2"),
                Instant.now().plusSeconds(3600));

        var created = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, ref, content, "ob-c-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "ob-s-" + suffix));
        var ver = applicationService.getVersion(actor, tenantId, venueId, created.announcementId(), 1);

        // 1. Failed verification (wrong fingerprint) leaves no orphaned work item
        String badWorkId = DynamoDbKeyFactory.reconciliationWorkId(
                tenantId, venueId, created.announcementId(), 1, "wrong-fp", "RECONCILE_VERIFIED_VERSION");
        assertThatThrownBy(() -> verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, created.announcementId(), 1, "wrong-fp", "ob-v-bad-" + suffix)))
                .isInstanceOf(BusinessConflictException.class);
        assertThat(workRepository.findById(tenantId, venueId, badWorkId)).isEmpty();

        // 2. Successful verification atomically creates work item and completes immediate processing
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, created.announcementId(), 1, ver.contentFingerprint(), "ob-v-ok-" + suffix));
        String workId = DynamoDbKeyFactory.reconciliationWorkId(
                tenantId, venueId, created.announcementId(), 1, ver.contentFingerprint(), "RECONCILE_VERIFIED_VERSION");
        ReconciliationWorkItem work = workRepository.findById(tenantId, venueId, workId).orElseThrow();
        assertThat(work.getStatus()).isEqualTo(ReconciliationWorkStatus.COMPLETED.name());
        assertThat(work.getContentFingerprint()).isEqualTo(ver.contentFingerprint());

        // 3. Repeated recovery is idempotent
        assertThat(recoveryService.processWork(tenantId, venueId, workId))
                .isEqualTo(ReconciliationWorkStatus.COMPLETED);
    }

    private void setupTenantVenueMember(String tenantId, String venueId, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem();
        t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId);
        t.setName("Outbox Tenant"); t.setStatus("ACTIVE"); t.setRevision(1L);
        t.setCreatedAt(Instant.now()); t.setUpdatedAt(Instant.now());
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId);
        v.setName("Outbox Venue"); v.setDomainType("RAILWAY"); v.setTimezone("Asia/Kolkata");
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
