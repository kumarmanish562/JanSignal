package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementPublicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.auth.persistence.OperatorMembershipItem;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryRequest;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.venue.domain.DomainType;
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
import java.util.Map;
import java.util.Set;
import java.util.UUID;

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
class CandidateDiscoveryIT {

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private AnnouncementPublicationService publicationService;
    @Autowired private CandidateDiscoveryService candidateDiscoveryService;

    @Test
    void discoversAuthoritativePublishedVersionAndExcludesOtherOccurrences() {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-cd-" + suffix;
        String venueId = "v-cd-" + suffix;
        String issuer = "https://cognito.example.com/pool";
        String subject = "op-cd-" + suffix;
        ActorIdentity actor = new ActorIdentity(issuer, subject);

        setupTenantVenueMember(tenantId, venueId, issuer, subject);

        SubjectReference ref = new SubjectReference("TRAIN", "12855", "DEMO-001", "Train 12855");
        AnnouncementContent content = new AnnouncementContent(
                "Platform info", "Train 12855 at Platform 2", "Platform 2", null, "Proceed",
                AnnouncementPriority.HIGH, "en", Map.of("trainNumber", "12855", "platform", "2"),
                Instant.now().plusSeconds(3600));

        var created = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, AnnouncementCategory.PLATFORM_CHANGE, ref, content, "cd-c1-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "cd-s1-" + suffix));
        var ver = applicationService.getVersion(actor, tenantId, venueId, created.announcementId(), 1);
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, created.announcementId(), 1, ver.contentFingerprint(), "cd-v1-" + suffix));
        publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "cd-p1-" + suffix));

        SubjectIdentity subId = SubjectIdentity.from(tenantId, venueId, DomainType.RAILWAY, null, ref);
        CandidateDiscoveryResult result = candidateDiscoveryService.discover(new CandidateDiscoveryRequest(
                tenantId, venueId, DomainType.RAILWAY, null,
                created.announcementId(), 2, subId, AnnouncementCategory.PLATFORM_CHANGE, Instant.now()));

        assertThat(result.status()).isEqualTo(CandidateDiscoveryStatus.AUTHORITATIVE_FOUND);
        assertThat(result.authoritativeCurrent()).isNotNull();
        assertThat(result.authoritativeCurrent().versionNumber()).isEqualTo(1);
        assertThat(result.authoritativeCurrent().content().location()).isEqualTo("Platform 2");

        // Different occurrence returns NO_CANDIDATES_OBSERVED
        SubjectIdentity otherOcc = SubjectIdentity.from(tenantId, venueId, DomainType.RAILWAY, null,
                new SubjectReference("TRAIN", "12855", "DEMO-002", "Train 12855"));
        CandidateDiscoveryResult otherResult = candidateDiscoveryService.discover(new CandidateDiscoveryRequest(
                tenantId, venueId, DomainType.RAILWAY, null,
                "new-ann-" + suffix, 1, otherOcc, AnnouncementCategory.PLATFORM_CHANGE, Instant.now()));
        assertThat(otherResult.status()).isEqualTo(CandidateDiscoveryStatus.NO_CANDIDATES_OBSERVED);
        assertThat(otherResult.candidates()).isEmpty();
    }

    private void setupTenantVenueMember(String tenantId, String venueId, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem(); t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId); t.setStatus("ACTIVE");
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem(); v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId); v.setDomainType("RAILWAY"); v.setStatus("ACTIVE");
        vTable.putItem(v);

        DynamoDbKey mKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
        OperatorMembershipItem m = new OperatorMembershipItem();
        m.setPk(mKey.pk()); m.setSk(mKey.sk()); m.setTenantId(tenantId); m.setStatus("ACTIVE");
        m.setMembershipRevision(1L); m.setRoles(Set.of("OPERATOR", "VERIFIER")); m.setVenueIds(Set.of(venueId));
        mTable.putItem(m);
    }
}
