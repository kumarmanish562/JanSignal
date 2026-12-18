package com.nobitech.jansignal.reconciliation.application;

import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementValidity;
import com.nobitech.jansignal.announcement.domain.SubjectIdentity;
import com.nobitech.jansignal.announcement.persistence.AnnouncementItem;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry;
import com.nobitech.jansignal.common.persistence.PagedResult;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryRequest;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryResult;
import com.nobitech.jansignal.reconciliation.domain.CandidateDiscoveryStatus;
import com.nobitech.jansignal.reconciliation.domain.ReconciliationCandidate;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockItem;
import com.nobitech.jansignal.reconciliation.persistence.SubjectLockRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class CandidateDiscoveryService {

    static final int PAGE_SIZE = 25;
    static final int MAX_PAGES = 5;
    static final int MAX_CANDIDATES = 50;

    private final AnnouncementRepository announcementRepository;
    private final CurrentPublicationRepository currentPublicationRepository;
    private final SubjectLockRepository subjectLockRepository;
    private final DomainPolicyRegistry policyRegistry;

    public CandidateDiscoveryService(
            AnnouncementRepository announcementRepository,
            CurrentPublicationRepository currentPublicationRepository) {
        this(announcementRepository, currentPublicationRepository, null, new DomainPolicyRegistry());
    }

    @Autowired
    public CandidateDiscoveryService(
            AnnouncementRepository announcementRepository,
            CurrentPublicationRepository currentPublicationRepository,
            SubjectLockRepository subjectLockRepository) {
        this(announcementRepository, currentPublicationRepository, subjectLockRepository, new DomainPolicyRegistry());
    }

    public CandidateDiscoveryService(
            AnnouncementRepository announcementRepository,
            CurrentPublicationRepository currentPublicationRepository,
            DomainPolicyRegistry policyRegistry) {
        this(announcementRepository, currentPublicationRepository, null, policyRegistry);
    }

    public CandidateDiscoveryService(
            AnnouncementRepository announcementRepository,
            CurrentPublicationRepository currentPublicationRepository,
            SubjectLockRepository subjectLockRepository,
            DomainPolicyRegistry policyRegistry) {
        this.announcementRepository = announcementRepository;
        this.currentPublicationRepository = currentPublicationRepository;
        this.subjectLockRepository = subjectLockRepository;
        this.policyRegistry = policyRegistry;
    }

    public CandidateDiscoveryResult discover(CandidateDiscoveryRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        policyRegistry.resolve(request.domainType(), request.customDomainKey());

        Map<String, ReconciliationCandidate> deduped = new LinkedHashMap<>();
        List<String> reasons = new ArrayList<>();
        Instant now = request.analyzedAt();

        // 1. Same-aggregate direct CURRENT discovery
        Optional<CurrentPublicationItem> sameAggCurrent = currentPublicationRepository.findCurrent(
                request.tenantId(), request.venueId(), request.incomingAnnouncementId());
        if (sameAggCurrent.isPresent()) {
            addIfEligible(sameAggCurrent.get(), request, now, deduped);
        }

        // 2. Conservative handling for GENERAL or missing SubjectIdentity
        SubjectIdentity sub = request.subjectIdentity();
        if (request.category() == AnnouncementCategory.GENERAL || sub == null) {
            reasons.add(request.category() == AnnouncementCategory.GENERAL
                    ? "GENERAL_CONSERVATIVE_POLICY"
                    : "MISSING_SUBJECT_IDENTITY");
            ReconciliationCandidate auth = deduped.values().stream().findFirst().orElse(null);
            CandidateDiscoveryStatus status = auth != null
                    ? CandidateDiscoveryStatus.AUTHORITATIVE_FOUND
                    : CandidateDiscoveryStatus.INSUFFICIENT_SUBJECT_IDENTITY;
            return new CandidateDiscoveryResult(
                    status, auth, List.copyOf(deduped.values()), reasons, false, auth != null, false);
        }

        // 2b. Authoritative SUBJLOCK base-table ownership lookup (independent of GSI2 eventual consistency)
        if (subjectLockRepository != null) {
            Optional<SubjectLockItem> lockOpt = subjectLockRepository.findLock(
                    request.tenantId(),
                    request.venueId(),
                    request.domainType().name(),
                    sub.subjectType(),
                    sub.subjectIdentifier(),
                    sub.occurrenceKey(),
                    request.category().name());
            if (lockOpt.isPresent() && lockOpt.get().getAnnouncementId() != null) {
                currentPublicationRepository.findCurrent(
                                request.tenantId(), request.venueId(), lockOpt.get().getAnnouncementId())
                        .ifPresent(cur -> addIfEligible(cur, request, now, deduped));
                reasons.add("AUTHORITATIVE_SUBJECT_LOCK_CHECKED");
            }
        }

        // 3. Bounded GSI2 subject occurrence discovery with strongly consistent CURRENT revalidation
        boolean queryLimitsReached = false;
        Map<String, AttributeValue> cursor = null;
        for (int pageIdx = 0; pageIdx < MAX_PAGES && deduped.size() < MAX_CANDIDATES; pageIdx++) {
            PagedResult<AnnouncementItem> page = announcementRepository.findBySubjectOccurrence(
                    request.tenantId(), request.venueId(),
                    sub.subjectType(), sub.subjectIdentifier(), sub.occurrenceKey(),
                    PAGE_SIZE, cursor);
            for (AnnouncementItem item : page.items()) {
                if (deduped.size() >= MAX_CANDIDATES) {
                    queryLimitsReached = true;
                    break;
                }
                if (item.getAnnouncementId() == null) {
                    continue;
                }
                currentPublicationRepository.findCurrent(
                                request.tenantId(), request.venueId(), item.getAnnouncementId())
                        .ifPresent(cp -> addIfEligible(cp, request, now, deduped));
            }
            cursor = page.lastEvaluatedKey();
            if (cursor == null || cursor.isEmpty()) {
                break;
            }
            if (pageIdx == MAX_PAGES - 1) {
                queryLimitsReached = true;
            }
        }

        List<ReconciliationCandidate> candidates = List.copyOf(deduped.values());
        ReconciliationCandidate auth = candidates.isEmpty() ? null : candidates.get(0);
        CandidateDiscoveryStatus status;
        if (queryLimitsReached) {
            status = CandidateDiscoveryStatus.BOUNDED_INCOMPLETE;
            reasons.add("DISCOVERY_BOUND_REACHED");
        } else if (auth != null) {
            status = CandidateDiscoveryStatus.AUTHORITATIVE_FOUND;
            reasons.add("AUTHORITATIVE_CURRENT_DISCOVERED");
        } else {
            status = CandidateDiscoveryStatus.NO_CANDIDATES_OBSERVED;
            reasons.add("NO_ACTIVE_AUTHORITATIVE_CANDIDATE");
        }

        return new CandidateDiscoveryResult(
                status, auth, candidates, reasons, queryLimitsReached, auth != null, queryLimitsReached);
    }

    private void addIfEligible(
            CurrentPublicationItem cp,
            CandidateDiscoveryRequest request,
            Instant now,
            Map<String, ReconciliationCandidate> deduped) {
        if (!request.tenantId().equals(cp.getTenantId()) || !request.venueId().equals(cp.getVenueId())) {
            return;
        }
        if (request.incomingAnnouncementId().equals(cp.getAnnouncementId())
                && request.incomingVersionNumber() == cp.getPublishedVersionNumber()) {
            return;
        }
        if (!new AnnouncementValidity(cp.getExpiresAt()).isActiveAt(now)) {
            return;
        }
        ReconciliationCandidate mapped = ReconciliationCandidateMapper.fromCurrentPublication(
                cp, request.domainType(), request.customDomainKey());
        String key = mapped.tenantId() + "|" + mapped.venueId() + "|" + mapped.announcementId() + "|" + mapped.versionNumber();
        deduped.putIfAbsent(key, mapped);
    }
}
