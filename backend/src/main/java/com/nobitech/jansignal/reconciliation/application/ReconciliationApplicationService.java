package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementMapper;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.common.persistence.DynamoDbKey;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryRequest;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CorrectionEvidence;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationOutcome;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationResult;
import com.nobitech.jansignal.reconciliation.domain.TemporalEvidence;
import com.nobitech.jansignal.reconciliation.engine.ReconciliationEngine;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbTable;
import software.amazon.awssdk.enhanced.dynamodb.Expression;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;
import software.amazon.awssdk.services.dynamodb.model.ConditionalCheckFailedException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class ReconciliationApplicationService {

    private final CandidateDiscoveryService discoveryService;
    private final ReconciliationEngine reconciliationEngine;
    private final DynamoDbTable<ReconciliationRecordItem> reconTable;

    public ReconciliationApplicationService(
            CandidateDiscoveryService discoveryService,
            DynamoDbEnhancedClient enhancedClient,
            DynamoDbProperties properties) {
        this.discoveryService = discoveryService;
        this.reconciliationEngine = new ReconciliationEngine();
        this.reconTable = enhancedClient.table(
                properties.getTableName(), TableSchema.fromBean(ReconciliationRecordItem.class));
    }

    public ReconciliationResult reconcileVerifiedVersion(
            Announcement ann,
            AnnouncementVersion ver,
            DomainType domainType,
            String customDomainKey,
            Instant now) {
        SubjectIdentity subId = ann.subjectReference() == null
                ? null
                : SubjectIdentity.from(ann.tenantId(), ann.venueId(), domainType, customDomainKey, ann.subjectReference());

        CandidateDiscoveryResult discovery = discoveryService.discover(new CandidateDiscoveryRequest(
                ann.tenantId(), ann.venueId(), domainType, customDomainKey,
                ann.announcementId(), ver.versionNumber(), subId, ann.category(), now));

        ReconciliationCandidate incoming = new ReconciliationCandidate(
                ann.tenantId(), ann.venueId(), ann.announcementId(), ver.versionNumber(),
                subId, ann.category(), ver.content(), ver.contentFingerprint(),
                ver.verificationStatus(), ver.publicationStatus(), null,
                null, ver.createdAt(), ver.content().expiresAt());

        boolean sameAggUpdate = discovery.authoritativeCurrent() != null
                && ann.announcementId().equals(discovery.authoritativeCurrent().announcementId());
        CorrectionEvidence corrEv = new CorrectionEvidence(
                sameAggUpdate, ann.announcementId(),
                discovery.authoritativeCurrent() == null ? null : discovery.authoritativeCurrent().versionNumber(),
                sameAggUpdate);

        ReconciliationResult result = reconciliationEngine.reconcile(
                incoming, discovery, domainType, customDomainKey,
                TemporalEvidence.fromCandidate(incoming, false), corrEv, now);

        if (shouldPersistConflict(result.outcome()) && discovery.authoritativeCurrent() != null) {
            persistPendingConflictIfAbsent(result, discovery.authoritativeCurrent(), now);
        }
        return result;
    }

    private boolean shouldPersistConflict(ReconciliationOutcome outcome) {
        return outcome == ReconciliationOutcome.CONTRADICTION
                || outcome == ReconciliationOutcome.CORRECTION_CANDIDATE
                || outcome == ReconciliationOutcome.STALE_INFORMATION
                || outcome == ReconciliationOutcome.AMBIGUOUS;
    }

    private void persistPendingConflictIfAbsent(
            ReconciliationResult result,
            ReconciliationCandidate current,
            Instant now) {
        ReconciliationCandidate incoming = result.candidate();
        String reconId = deterministicReconId(incoming, current);
        DynamoDbKey key = DynamoDbKeyFactory.reconciliationKey(incoming.tenantId(), incoming.venueId(), reconId);

        ReconciliationRecordItem item = new ReconciliationRecordItem();
        item.setPk(key.pk());
        item.setSk(key.sk());
        item.setReconciliationId(reconId);
        item.setTenantId(incoming.tenantId());
        item.setVenueId(incoming.venueId());
        item.setStatus("PENDING");
        item.setMatchOutcome(result.outcome().name());
        item.setCandidateAnnouncementIds(java.util.List.of(incoming.announcementId()));
        item.setGsi1Pk("CONFLICTQ#" + incoming.tenantId() + "#" + incoming.venueId());
        item.setGsi1Sk("STATUS#PENDING#" + now);
        item.setSelectedAnnouncementId(incoming.announcementId());
        item.setSelectedVersion(incoming.versionNumber());
        item.setExpectedPublicationRevision(current.publicationRevision());
        item.setCreatedAt(now);

        try {
            reconTable.putItem(r -> r
                    .item(item)
                    .conditionExpression(Expression.builder().expression("attribute_not_exists(PK)").build()));
        } catch (ConditionalCheckFailedException ignored) {
            // Idempotent: equivalent conflict already persisted.
        }
    }

    private String deterministicReconId(ReconciliationCandidate incoming, ReconciliationCandidate current) {
        String raw = String.join("|",
                incoming.tenantId(), incoming.venueId(),
                incoming.announcementId(), String.valueOf(incoming.versionNumber()),
                String.valueOf(incoming.contentFingerprint()),
                current.announcementId(), String.valueOf(current.versionNumber()),
                String.valueOf(current.publicationRevision()));
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return "rec-" + HexFormat.of().formatHex(hash).substring(0, 24);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
