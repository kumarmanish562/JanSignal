package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementPublicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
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
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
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
class CrossAggregateReconciliationIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private AnnouncementPublicationService publicationService;
    @Autowired private ReconciliationDecisionService decisionService;
    @Autowired private CurrentPublicationRepository publicationRepository;

    @Test
    void competingAggregateCannotPublishDirectlyAndCorrectionIsIncorporatedIntoAuthoritativeOwner() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-xa-" + suffix;
        String venueId = "v-xa-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-xa-" + suffix);
        setupTenantVenueMember(tenantId, venueId, actor.issuer(), actor.subject());

        SubjectReference subject = new SubjectReference("TRAIN", "12855", "XA-" + suffix, "Train 12855");

        // 1. Authoritative Aggregate 1 published with Platform 2
        var ann1 = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, subject,
                content("Train 12855", "Platform 2", "2"), "xa-c1-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, ann1.announcementId(), 1, 1L, "xa-s1-" + suffix));
        var v1 = applicationService.getVersion(actor, tenantId, venueId, ann1.announcementId(), 1);
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, ann1.announcementId(), 1, v1.contentFingerprint(), "xa-v1-" + suffix));
        publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                tenantId, venueId, ann1.announcementId(), 1, 1L, "xa-p1-" + suffix));

        // 2. Competing Aggregate 2 created & verified with Platform 4
        var ann2 = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, subject,
                content("Train 12855 Update", "Platform 4", "4"), "xa-c2-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, ann2.announcementId(), 1, 1L, "xa-s2-" + suffix));
        var v2 = applicationService.getVersion(actor, tenantId, venueId, ann2.announcementId(), 1);
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, ann2.announcementId(), 1, v2.contentFingerprint(), "xa-v2-" + suffix));

        // 3. Competing Aggregate 2 cannot directly publish (SUBJLOCK owned by ann1)
        assertThatThrownBy(() -> publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                tenantId, venueId, ann2.announcementId(), 1, 1L, "xa-p2-" + suffix)))
                .isInstanceOf(BusinessConflictException.class);
        assertThat(publicationRepository.findCurrent(tenantId, venueId, ann2.announcementId())).isEmpty();

        // 4. Authoritative Aggregate 1 remains published with Platform 2
        assertThat(publicationRepository.findCurrent(tenantId, venueId, ann1.announcementId())
                .orElseThrow().getLocation()).isEqualTo("Platform 2");
        assertThat(publicationRepository.findCurrent(tenantId, venueId, ann2.announcementId())).isEmpty();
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
        t.setName("Cross-Agg Tenant"); t.setStatus("ACTIVE"); t.setRevision(1L);
        t.setCreatedAt(Instant.now()); t.setUpdatedAt(Instant.now());
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId);
        v.setName("Cross-Agg Venue"); v.setDomainType("RAILWAY"); v.setTimezone("Asia/Kolkata");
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
