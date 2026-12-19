package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SupersedePublicationCommand;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.lifecycle.AnnouncementLifecyclePolicy;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementTransactionRepository;
import com.nobitech.jansignal.announcement.validation.AnnouncementValidator;
import com.nobitech.jansignal.announcement.validation.DomainPolicy;
import com.nobitech.jansignal.announcement.validation.DomainPolicyRegistry;
import com.nobitech.jansignal.auth.application.AuthorizedContext;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.IdempotencyItem;
import com.nobitech.jansignal.common.persistence.IdempotencyRepository;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationItem;
import com.nobitech.jansignal.publication.persistence.CurrentPublicationRepository;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRecordItem;
import com.nobitech.jansignal.reconciliation.persistence.ReconciliationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementPublicationService {

        private final VenueAuthorizationService authorizationService;
        private final AnnouncementRepository announcementRepository;
        private final CurrentPublicationRepository currentPublicationRepository;
        private final ReconciliationRepository reconciliationRepository;
        private final AnnouncementTransactionRepository transactionRepository;
        private final IdempotencyRepository idempotencyRepository;
        private final DomainPolicyRegistry policyRegistry;
        private final AnnouncementLifecyclePolicy lifecyclePolicy;
        private final Clock clock;
        @Autowired(required = false)
        private ApplicationEventPublisher eventPublisher;

        @Autowired
        public AnnouncementPublicationService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        CurrentPublicationRepository currentPublicationRepository,
                        ReconciliationRepository reconciliationRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository) {
                this(authorizationService, announcementRepository, currentPublicationRepository,
                                reconciliationRepository, transactionRepository, idempotencyRepository,
                                new DomainPolicyRegistry(),
                                new AnnouncementLifecyclePolicy(new AnnouncementValidator()), Clock.systemUTC());
        }

        public AnnouncementPublicationService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        CurrentPublicationRepository currentPublicationRepository,
                        ReconciliationRepository reconciliationRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository,
                        DomainPolicyRegistry policyRegistry,
                        AnnouncementLifecyclePolicy lifecyclePolicy,
                        Clock clock) {
                this.authorizationService = authorizationService;
                this.announcementRepository = announcementRepository;
                this.currentPublicationRepository = currentPublicationRepository;
                this.reconciliationRepository = reconciliationRepository;
                this.transactionRepository = transactionRepository;
                this.idempotencyRepository = idempotencyRepository;
                this.policyRegistry = policyRegistry;
                this.lifecyclePolicy = lifecyclePolicy;
                this.clock = clock;
        }

        public AnnouncementOperationResult publishInitial(ActorIdentity actor, PublishAnnouncementCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "VERIFIER");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("PUBLISH_INITIAL", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.versionNumber()),
                                String.valueOf(cmd.expectedAggregateRevision()));

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "PUBLISH_INITIAL", cmd.idempotencyKey(),
                                reqHash, now, cmd.versionNumber(), 1L);
                if (replay.isPresent()) {
                        return replay.get();
                }

                Announcement ann = announcementRepository.findMeta(ctx.tenantId(), ctx.venueId(), cmd.announcementId())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
                AnnouncementVersion ver = announcementRepository
                                .findVersion(ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement version not found"));

                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());
                lifecyclePolicy.validateInitialPublication(ann, ver, policy, now);

                long nextPubSeq = ann.publicationSequence() + 1;
                boolean requireLock = policy.requiresSubjectLock(ann.category(), ann.subjectReference());
                AnnouncementContent c = ver.content();

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "VERIFIER");
                var txRes = transactionRepository.publishInitial(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                cmd.expectedAggregateRevision(), nextPubSeq,
                                ctx.domainType().name(), ann.category().name(), c.priority().name(),
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                AnnouncementMapper.toEmbeddable(ann.subjectReference()), c.domainAttributes(),
                                ver.contentFingerprint(), c.expiresAt(), requireLock,
                                txActor, cmd.idempotencyKey(), reqHash, now);

                publishNotificationSafely(ctx.tenantId(), ctx.venueId(), txRes.announcementId(), "PUBLISHED", now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.VERIFIED, PublicationStatus.PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public AnnouncementOperationResult supersedePublication(ActorIdentity actor, SupersedePublicationCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "VERIFIER");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("SUPERSEDE", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.newVersionNumber()),
                                String.valueOf(cmd.expectedAggregateRevision()),
                                String.valueOf(cmd.expectedPublicationRevision()),
                                cmd.reconciliationId());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "SUPERSEDE", cmd.idempotencyKey(),
                                reqHash, now, cmd.newVersionNumber(), cmd.expectedPublicationRevision() + 1);
                if (replay.isPresent()) {
                        return replay.get();
                }

                Announcement ann = announcementRepository.findMeta(ctx.tenantId(), ctx.venueId(), cmd.announcementId())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
                CurrentPublicationItem curItem = currentPublicationRepository
                                .findCurrent(ctx.tenantId(), ctx.venueId(), cmd.announcementId())
                                .orElseThrow(() -> new BusinessConflictException(
                                                "No active CurrentPublication to supersede"));
                AnnouncementVersion newVer = announcementRepository
                                .findVersion(ctx.tenantId(), ctx.venueId(), cmd.announcementId(),
                                                cmd.newVersionNumber())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Replacement version not found"));

                boolean reconciliationApproved = false;
                if (cmd.reconciliationId() != null && !cmd.reconciliationId().isBlank()) {
                        ReconciliationRecordItem rec = reconciliationRepository
                                        .findById(ctx.tenantId(), ctx.venueId(), cmd.reconciliationId())
                                        .orElseThrow(() -> new BusinessConflictException(
                                                        "Reconciliation record not found"));
                        if ("RESOLVED".equals(rec.getStatus())
                                        && "APPROVE_SUPERSESSION".equals(rec.getResolutionType())
                                        && cmd.announcementId().equals(rec.getSelectedAnnouncementId())
                                        && Integer.valueOf(cmd.newVersionNumber()).equals(rec.getSelectedVersion())
                                        && Long.valueOf(cmd.expectedPublicationRevision())
                                                        .equals(rec.getExpectedPublicationRevision())) {
                                reconciliationApproved = true;
                        }
                }

                CurrentPublication currentDomain = new CurrentPublication(
                                curItem.getAnnouncementId(), curItem.getTenantId(), curItem.getVenueId(),
                                curItem.getPublishedVersionNumber(), curItem.getPublicationRevision(),
                                ann.category(),
                                new AnnouncementContent(curItem.getTitle(), curItem.getMessage(), curItem.getLocation(),
                                                curItem.getScheduledTime(), curItem.getRequiredAction(),
                                                com.nobitech.jansignal.announcement.domain.AnnouncementPriority
                                                                .valueOf(curItem.getPriority()),
                                                "en", curItem.getDomainAttributes(), curItem.getExpiresAt()),
                                AnnouncementMapper.toDomain(curItem.getSubjectReference()),
                                curItem.getSourceContentFingerprint(), curItem.getPublishedAt());

                lifecyclePolicy.validateSupersession(ann, currentDomain, newVer, reconciliationApproved, now);

                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());
                boolean requireLock = policy.requiresSubjectLock(ann.category(), ann.subjectReference());
                long nextPubSeq = ann.publicationSequence() + 1;
                AnnouncementContent c = newVer.content();

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "VERIFIER");
                var txRes = transactionRepository.supersedePublication(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(),
                                curItem.getPublishedVersionNumber(), cmd.newVersionNumber(),
                                cmd.expectedAggregateRevision(), cmd.expectedPublicationRevision(), nextPubSeq,
                                ctx.domainType().name(), ann.category().name(), c.priority().name(),
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                AnnouncementMapper.toEmbeddable(ann.subjectReference()), c.domainAttributes(),
                                newVer.contentFingerprint(), c.expiresAt(), requireLock,
                                cmd.reconciliationId(),
                                txActor, cmd.idempotencyKey(), reqHash, now);

                publishNotificationSafely(ctx.tenantId(), ctx.venueId(), txRes.announcementId(), "SUPERSEDED", now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.VERIFIED, PublicationStatus.PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        private void publishNotificationSafely(String tenantId, String venueId, String announcementId, String eventType, Instant now) {
                if (eventPublisher == null) {
                        return;
                }
                try {
                        eventPublisher.publishEvent(new PublicFeedChangeEvent(tenantId, venueId, announcementId, eventType, now));
                } catch (Exception ignored) {
                        // SSE delivery failure must never affect authoritative publication
                }
        }

        private Optional<AnnouncementOperationResult> checkReplay(
                        AuthorizedContext ctx, String op, String idempotencyKey, String reqHash, Instant now,
                        int versionNumber, long revision) {
                Optional<IdempotencyItem> existing = idempotencyRepository.findRecord(
                                ctx.tenantId(), ctx.venueId(), op, ctx.actor().issuer(), ctx.actor().subject(),
                                idempotencyKey);
                if (existing.isPresent()) {
                        IdempotencyItem item = existing.get();
                        if (item.getExpiresAt() != null && item.getExpiresAt().isAfter(now)) {
                                if (!reqHash.equals(item.getRequestHash())) {
                                        throw new BusinessConflictException(
                                                        "Idempotency key reused with different request payload");
                                }
                                return Optional.of(new AnnouncementOperationResult(
                                                item.getResourceId(), versionNumber, VerificationStatus.VERIFIED,
                                                PublicationStatus.PUBLISHED, revision, true));
                        }
                }
                return Optional.empty();
        }
}
