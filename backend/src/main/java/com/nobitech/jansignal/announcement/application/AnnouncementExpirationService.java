package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.lifecycle.AnnouncementLifecyclePolicy;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementTransactionRepository;
import com.nobitech.jansignal.announcement.validation.AnnouncementValidator;
import com.nobitech.jansignal.announcement.validation.DomainPolicy;
import com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementExpirationService {

        private final AnnouncementRepository announcementRepository;
        private final CurrentPublicationRepository currentPublicationRepository;
        private final AnnouncementTransactionRepository transactionRepository;
        private final DomainPolicyRegistry policyRegistry;
        private final AnnouncementLifecyclePolicy lifecyclePolicy;
        private final Clock clock;

        @Autowired
        public AnnouncementExpirationService(
                        AnnouncementRepository announcementRepository,
                        CurrentPublicationRepository currentPublicationRepository,
                        AnnouncementTransactionRepository transactionRepository) {
                this(announcementRepository, currentPublicationRepository, transactionRepository,
                                new DomainPolicyRegistry(),
                                new AnnouncementLifecyclePolicy(new AnnouncementValidator()), Clock.systemUTC());
        }

        public AnnouncementExpirationService(
                        AnnouncementRepository announcementRepository,
                        CurrentPublicationRepository currentPublicationRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        DomainPolicyRegistry policyRegistry,
                        AnnouncementLifecyclePolicy lifecyclePolicy,
                        Clock clock) {
                this.announcementRepository = announcementRepository;
                this.currentPublicationRepository = currentPublicationRepository;
                this.transactionRepository = transactionRepository;
                this.policyRegistry = policyRegistry;
                this.lifecyclePolicy = lifecyclePolicy;
                this.clock = clock;
        }

        public AnnouncementOperationResult expirePublished(
                        String tenantId, String venueId, String announcementId, long expectedPublicationRevision) {
                Instant now = clock.instant();
                Announcement ann = announcementRepository.findMeta(tenantId, venueId, announcementId)
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
                CurrentPublicationItem curItem = currentPublicationRepository
                                .findCurrent(tenantId, venueId, announcementId)
                                .orElseThrow(() -> new BusinessConflictException(
                                                "No active CurrentPublication to expire"));
                AnnouncementVersion ver = announcementRepository
                                .findVersion(tenantId, venueId, announcementId, curItem.getPublishedVersionNumber())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement version not found"));

                CurrentPublication currentDomain = new CurrentPublication(
                                curItem.getAnnouncementId(), curItem.getTenantId(), curItem.getVenueId(),
                                curItem.getPublishedVersionNumber(), curItem.getPublicationRevision(),
                                ann.category(),
                                new AnnouncementContent(curItem.getTitle(), curItem.getMessage(), curItem.getLocation(),
                                                curItem.getScheduledTime(), curItem.getRequiredAction(),
                                                AnnouncementPriority.valueOf(curItem.getPriority()),
                                                "en", curItem.getDomainAttributes(), curItem.getExpiresAt()),
                                AnnouncementMapper.toDomain(curItem.getSubjectReference()),
                                curItem.getSourceContentFingerprint(), curItem.getPublishedAt());

                lifecyclePolicy.validateExpiration(ver, currentDomain, expectedPublicationRevision, now);

                DomainPolicy policy = policyRegistry.resolve(ann.domainType(), null);
                boolean hasLock = policy.requiresSubjectLock(ann.category(), ann.subjectReference());

                transactionRepository.expirePublished(
                                tenantId, venueId, announcementId, curItem.getPublishedVersionNumber(),
                                ann.aggregateRevision(), expectedPublicationRevision,
                                ann.domainType().name(), ann.category().name(),
                                AnnouncementMapper.toEmbeddable(ann.subjectReference()), hasLock, now);

                return new AnnouncementOperationResult(
                                announcementId, curItem.getPublishedVersionNumber(),
                                VerificationStatus.VERIFIED, PublicationStatus.EXPIRED,
                                ann.aggregateRevision() + 1, false);
        }
}
