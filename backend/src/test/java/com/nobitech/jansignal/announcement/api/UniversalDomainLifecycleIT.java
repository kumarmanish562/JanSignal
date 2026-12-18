package com.nobitech.jansignal.announcement.api;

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
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.application.ReconciliationDecisionService;
import com.nobitech.jansignal.venue.domain.DomainType;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("local")
@Tag("dynamodb-local")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000",
        "jansignal.dynamodb.table-name=jansignal-local-core",
        "jansignal.dynamodb.region=ap-south-1"
})
class UniversalDomainLifecycleIT {

    record DomainScenario(
            DomainType domainType,
            AnnouncementCategory category,
            String subjectType,
            String subjectId,
            String displayLabel,
            String initialLocation,
            String correctedLocation,
            Map<String, String> initialAttrs,
            Map<String, String> correctedAttrs) {
    }

    static Stream<DomainScenario> allSixDomains() {
        return Stream.of(
                new DomainScenario(DomainType.RAILWAY, AnnouncementCategory.PLATFORM_CHANGE,
                        "TRAIN", "12855", "Train 12855", "Platform 2", "Platform 4",
                        Map.of("trainNumber", "12855", "platform", "2"),
                        Map.of("trainNumber", "12855", "platform", "4")),
                new DomainScenario(DomainType.AIRPORT, AnnouncementCategory.GATE_CHANGE,
                        "FLIGHT", "JS204", "Flight JS204", "Gate A12", "Gate B6",
                        Map.of("flight", "JS204", "gate", "A12"),
                        Map.of("flight", "JS204", "gate", "B6")),
                new DomainScenario(DomainType.HOSPITAL, AnnouncementCategory.QUEUE_UPDATE,
                        "TOKEN", "OPD101", "OPD Session OPD101", "Room 12", "Room 18",
                        Map.of("department", "General", "room", "12"),
                        Map.of("department", "General", "room", "18")),
                new DomainScenario(DomainType.UNIVERSITY, AnnouncementCategory.SCHEDULE_UPDATE,
                        "EXAM", "CS301", "Exam CS301", "Hall A", "Hall C",
                        Map.of("courseCode", "CS301", "hall", "Hall A"),
                        Map.of("courseCode", "CS301", "hall", "Hall C")),
                new DomainScenario(DomainType.WEDDING, AnnouncementCategory.SCHEDULE_UPDATE,
                        "CEREMONY", "CER001", "Ceremony CER001", "Hall 1", "Hall 2",
                        Map.of("ceremonyName", "Sangeet", "hall", "Hall 1"),
                        Map.of("ceremonyName", "Sangeet", "hall", "Hall 2")),
                new DomainScenario(DomainType.FESTIVAL, AnnouncementCategory.SCHEDULE_UPDATE,
                        "PERFORMANCE", "EVT101", "Event EVT101", "Stage A", "Stage B",
                        Map.of("stageName", "Main Stage", "stage", "Stage A"),
                        Map.of("stageName", "Main Stage", "stage", "Stage B"))
        );
    }

    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private AnnouncementPublicationService publicationService;
    @Autowired private ReconciliationDecisionService decisionService;
    @Autowired private CurrentPublicationRepository publicationRepository;

    @ParameterizedTest
    @MethodSource("allSixDomains")
    void executesFullLifecycleAndReconciliationForEverySupportedDomain(DomainScenario s) {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "t-ud-" + suffix;
        String venueId = "v-ud-" + suffix;
        ActorIdentity actor = new ActorIdentity("https://cognito.example.com/pool", "op-ud-" + suffix);
        setupTenantVenueMember(tenantId, venueId, s.domainType().name(), actor.issuer(), actor.subject());

        SubjectReference ref = new SubjectReference(s.subjectType(), s.subjectId(), "UD-" + suffix, s.displayLabel());
        AnnouncementContent c1 = new AnnouncementContent(
                s.displayLabel(), s.displayLabel() + " at " + s.initialLocation(), s.initialLocation(),
                "14:30", "Proceed", AnnouncementPriority.HIGH, "en", s.initialAttrs(), Instant.now().plusSeconds(3600));

        var created = applicationService.createDraft(actor, new CreateDraftCommand(
                tenantId, venueId, s.category(), ref, c1, "ud-c1-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "ud-s1-" + suffix));
        var v1 = applicationService.getVersion(actor, tenantId, venueId, created.announcementId(), 1);
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, created.announcementId(), 1, v1.contentFingerprint(), "ud-v1-" + suffix));
        publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 1, 1L, "ud-p1-" + suffix));

        assertThat(publicationRepository.findCurrent(tenantId, venueId, created.announcementId())
                .orElseThrow().getLocation()).isEqualTo(s.initialLocation());

        // Create & verify correction
        var meta = applicationService.getAnnouncement(actor, tenantId, venueId, created.announcementId());
        AnnouncementContent c2 = new AnnouncementContent(
                s.displayLabel() + " Update", s.displayLabel() + " moved to " + s.correctedLocation(), s.correctedLocation(),
                "14:30", "Proceed", AnnouncementPriority.HIGH, "en", s.correctedAttrs(), Instant.now().plusSeconds(3600));
        applicationService.createCorrection(actor, new CreateCorrectionCommand(
                tenantId, venueId, created.announcementId(), meta.aggregateRevision(), c2, "ud-c2-" + suffix));
        applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                tenantId, venueId, created.announcementId(), 2, 1L, "ud-s2-" + suffix));
        var v2 = applicationService.getVersion(actor, tenantId, venueId, created.announcementId(), 2);
        verificationService.verifyVersion(actor, new VerifyVersionCommand(
                tenantId, venueId, created.announcementId(), 2, v2.contentFingerprint(), "ud-v2-" + suffix));

        var pending = decisionService.listPendingConflicts(actor, tenantId, venueId, 10).stream()
                .filter(r -> created.announcementId().equals(r.getSelectedAnnouncementId()))
                .findFirst().orElseThrow();
        assertThat(pending.getStatus()).isEqualTo("PENDING");
        decisionService.resolveConflict(actor, tenantId, venueId, pending.getReconciliationId(),
                "APPROVE_SUPERSESSION", created.announcementId(), 2, 1L, "ud-res-" + suffix);

        // Version 1 remains current until explicit supersession
        assertThat(publicationRepository.findCurrent(tenantId, venueId, created.announcementId())
                .orElseThrow().getLocation()).isEqualTo(s.initialLocation());
    }

    private void setupTenantVenueMember(
            String tenantId, String venueId, String domainType, String issuer, String subject) {
        DynamoDbTable<TenantItem> tTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(TenantItem.class));
        DynamoDbTable<VenueItem> vTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(VenueItem.class));
        DynamoDbTable<OperatorMembershipItem> mTable = enhancedClient.table(properties.getTableName(), TableSchema.fromBean(OperatorMembershipItem.class));

        DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
        TenantItem t = new TenantItem();
        t.setPk(tKey.pk()); t.setSk(tKey.sk()); t.setTenantId(tenantId);
        t.setName("Universal Tenant"); t.setStatus("ACTIVE"); t.setRevision(1L);
        t.setCreatedAt(Instant.now()); t.setUpdatedAt(Instant.now());
        tTable.putItem(t);

        DynamoDbKey vKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
        VenueItem v = new VenueItem();
        v.setPk(vKey.pk()); v.setSk(vKey.sk()); v.setTenantId(tenantId); v.setVenueId(venueId);
        v.setName("Universal Venue"); v.setDomainType(domainType); v.setTimezone("Asia/Kolkata");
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
