package com.nobitech.jansignal.config.dynamodb;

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
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.application.CandidateDiscoveryService;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryRequest;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.venue.domain.DomainType;
import com.nobitech.jansignal.venue.persistence.TenantItem;
import com.nobitech.jansignal.venue.persistence.VenueItem;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;

import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("dynamodb-cloud")
@EnabledIfSystemProperty(named = "jansignal.cloud.it.enabled", matches = "true")
@SpringBootTest
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.reconciliation.worker.enabled=false"
})
class JanSignalCloudDomainPersistenceIT {

    @Autowired private DynamoDbClient dynamoDbClient;
    @Autowired private DynamoDbEnhancedClient enhancedClient;
    @Autowired private DynamoDbProperties properties;
    @Autowired private AnnouncementApplicationService applicationService;
    @Autowired private AnnouncementVerificationService verificationService;
    @Autowired private AnnouncementPublicationService publicationService;
    @Autowired private CandidateDiscoveryService candidateDiscoveryService;
    @Autowired private CurrentPublicationRepository currentPublicationRepository;

    static Stream<Arguments> sixDomainScenarios() {
        return Stream.of(
                Arguments.of(DomainType.RAILWAY, "TRAIN", "12855", "Platform 2", "Platform 4"),
                Arguments.of(DomainType.AIRPORT, "FLIGHT", "JS101", "Gate 5", "Gate 8"),
                Arguments.of(DomainType.HOSPITAL, "OPD", "OPD-01", "Room 12", "Room 15"),
                Arguments.of(DomainType.UNIVERSITY, "EXAM", "CS-101", "Hall A", "Hall C"),
                Arguments.of(DomainType.WEDDING, "CEREMONY", "WED-01", "Hall 1", "Hall 2"),
                Arguments.of(DomainType.FESTIVAL, "PERFORMANCE", "FEST-01", "Stage A", "Stage B")
        );
    }

    @ParameterizedTest
    @MethodSource("sixDomainScenarios")
    void verifiesSixDomainCloudPersistenceAndCandidateDiscovery(
            DomainType domainType,
            String subjectType,
            String subjectIdentifier,
            String initialLocation,
            String correctedLocation) {
        String runId = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "cloud-dom-" + runId;
        String venueId = "ven-" + runId;
        String issuer = "https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu";
        String subject = "cloud-op-" + runId;
        ActorIdentity actor = new ActorIdentity(issuer, subject);

        String table = properties.getTableName();
        Instant now = Instant.now();
        String createdAnnouncementId = null;
        System.out.println("Cloud IT synthetic namespace: tenantId=" + tenantId + ", venueId=" + venueId);

        try {
            TenantItem tenant = new TenantItem();
            DynamoDbKey tenantKey = DynamoDbKeyFactory.tenantKey(tenantId);
            tenant.setPk(tenantKey.pk());
            tenant.setSk(tenantKey.sk());
            tenant.setTenantId(tenantId);
            tenant.setName("Cloud IT " + domainType);
            tenant.setStatus("ACTIVE");
            tenant.setCreatedAt(now);
            enhancedClient.table(table, TableSchema.fromBean(TenantItem.class)).putItem(tenant);

            VenueItem venue = new VenueItem();
            DynamoDbKey venueKey = DynamoDbKeyFactory.venueKey(tenantId, venueId);
            venue.setPk(venueKey.pk());
            venue.setSk(venueKey.sk());
            venue.setTenantId(tenantId);
            venue.setVenueId(venueId);
            venue.setName("Cloud Venue " + domainType);
            venue.setDomainType(domainType.name());
            venue.setStatus("ACTIVE");
            venue.setCreatedAt(now);
            enhancedClient.table(table, TableSchema.fromBean(VenueItem.class)).putItem(venue);

            OperatorMembershipItem membership = new OperatorMembershipItem();
            DynamoDbKey memKey = DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject);
            membership.setPk(memKey.pk());
            membership.setSk(memKey.sk());
            membership.setTenantId(tenantId);
            membership.setIssuer(issuer);
            membership.setSubject(subject);
            membership.setRoles(Set.of("OPERATOR", "VERIFIER", "TENANT_ADMIN"));
            membership.setVenueIds(Set.of(venueId));
            membership.setStatus("ACTIVE");
            membership.setCreatedAt(now);
            enhancedClient.table(table, TableSchema.fromBean(OperatorMembershipItem.class)).putItem(membership);

            SubjectReference ref = new SubjectReference(subjectType, subjectIdentifier, "OCC-" + runId, subjectType + " " + subjectIdentifier);
            AnnouncementContent content = new AnnouncementContent(
                    "Notice " + subjectIdentifier,
                    "Proceed to " + initialLocation,
                    initialLocation,
                    null,
                    "Proceed",
                    AnnouncementPriority.NORMAL,
                    "en",
                    Map.of("location", initialLocation),
                    Instant.now().plusSeconds(3600));

            var draft = applicationService.createDraft(actor, new CreateDraftCommand(
                    tenantId, venueId, AnnouncementCategory.GENERAL, ref, content, "idem-" + runId));
            createdAnnouncementId = draft.announcementId();

            // Idempotency replay
            var replay = applicationService.createDraft(actor, new CreateDraftCommand(
                    tenantId, venueId, AnnouncementCategory.GENERAL, ref, content, "idem-" + runId));
            assertThat(replay.announcementId()).isEqualTo(draft.announcementId());

            applicationService.submitForVerification(actor, new SubmitAnnouncementCommand(
                    tenantId, venueId, draft.announcementId(), 1, 1L, "sub-" + runId));
            var ver = applicationService.getVersion(actor, tenantId, venueId, draft.announcementId(), 1);
            verificationService.verifyVersion(actor, new VerifyVersionCommand(
                    tenantId, venueId, draft.announcementId(), 1, ver.contentFingerprint(), "ver-" + runId));
            publicationService.publishInitial(actor, new PublishAnnouncementCommand(
                    tenantId, venueId, draft.announcementId(), 1, 1L, "pub-" + runId));

            SubjectIdentity subj = SubjectIdentity.from(tenantId, venueId, domainType, null, ref);
            CandidateDiscoveryResult discovery = candidateDiscoveryService.discover(new CandidateDiscoveryRequest(
                    tenantId, venueId, domainType, null,
                    draft.announcementId(), 2, subj, AnnouncementCategory.GENERAL, Instant.now()));
            assertThat(discovery.authoritativeCurrent()).isNotNull();
        } finally {
            java.util.List<DynamoDbKey> keysToDelete = new java.util.ArrayList<>();
            keysToDelete.add(DynamoDbKeyFactory.tenantKey(tenantId));
            keysToDelete.add(DynamoDbKeyFactory.venueKey(tenantId, venueId));
            keysToDelete.add(DynamoDbKeyFactory.operatorMembershipKey(tenantId, issuer, subject));
            if (createdAnnouncementId != null) {
                keysToDelete.add(DynamoDbKeyFactory.announcementMetaKey(tenantId, venueId, createdAnnouncementId));
                keysToDelete.add(DynamoDbKeyFactory.announcementVersionKey(tenantId, venueId, createdAnnouncementId, 1));
                keysToDelete.add(DynamoDbKeyFactory.currentPublicationKey(tenantId, venueId, createdAnnouncementId));
            }
            for (DynamoDbKey key : keysToDelete) {
                try {
                    dynamoDbClient.deleteItem(r -> r.tableName(table)
                            .key(Map.of("PK", software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromS(key.pk()),
                                    "SK", software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromS(key.sk()))));
                } catch (RuntimeException ignored) {
                    // Continue cleanup of remaining synthetic keys without masking test failures
                }
            }
            DynamoDbKey tKey = DynamoDbKeyFactory.tenantKey(tenantId);
            var verifyDeleted = dynamoDbClient.getItem(r -> r.tableName(table)
                    .key(Map.of("PK", software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromS(tKey.pk()),
                            "SK", software.amazon.awssdk.services.dynamodb.model.AttributeValue.fromS(tKey.sk())))
                    .consistentRead(true));
            assertThat(verifyDeleted.hasItem()).isFalse();
        }
    }
}
