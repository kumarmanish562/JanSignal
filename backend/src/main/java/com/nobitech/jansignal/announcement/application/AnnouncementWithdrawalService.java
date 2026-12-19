package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.WithdrawDraftCommand;
import com.nobitech.jansignal.announcement.application.command.WithdrawPublicationCommand;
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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementWithdrawalService {

        private final VenueAuthorizationService authorizationService;
        private final AnnouncementRepository announcementRepository;
        private final CurrentPublicationRepository currentPublicationRepository;
        private final AnnouncementTransactionRepository transactionRepository;
        private final IdempotencyRepository idempotencyRepository;
        private final DomainPolicyRegistry policyRegistry;
        private final AnnouncementLifecyclePolicy lifecyclePolicy;
        private final Clock clock;
        @Autowired(required = false)
        private ApplicationEventPublisher eventPublisher;

        @Autowired
        public AnnouncementWithdrawalService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        CurrentPublicationRepository currentPublicationRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository) {
                this(authorizationService, announcementRepository, currentPublicationRepository,
                                transactionRepository, idempotencyRepository,
                                new DomainPolicyRegistry(),
                                new AnnouncementLifecyclePolicy(new AnnouncementValidator()), Clock.systemUTC());
        }

        public AnnouncementWithdrawalService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        CurrentPublicationRepository currentPublicationRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository,
                        DomainPolicyRegistry policyRegistry,
                        AnnouncementLifecyclePolicy lifecyclePolicy,
                        Clock clock) {
                this.authorizationService = authorizationService;
                this.announcementRepository = announcementRepository;
                this.currentPublicationRepository = currentPublicationRepository;
                this.transactionRepository = transactionRepository;
                this.idempotencyRepository = idempotencyRepository;
                this.policyRegistry = policyRegistry;
                this.lifecyclePolicy = lifecyclePolicy;
                this.clock = clock;
        }

        public AnnouncementOperationResult withdrawDraft(ActorIdentity actor, WithdrawDraftCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "OPERATOR");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("WITHDRAW_DRAFT", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.versionNumber()),
                                String.valueOf(cmd.expectedDraftRevision()), cmd.reason());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "WITHDRAW_DRAFT", cmd.idempotencyKey(),
                                reqHash, now,
                                cmd.versionNumber(), VerificationStatus.WITHDRAWN, PublicationStatus.NOT_PUBLISHED,
                                cmd.expectedDraftRevision());
                if (replay.isPresent()) {
                        return replay.get();
                }

                AnnouncementVersion ver = announcementRepository
                                .findVersion(ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement version not found"));

                lifecyclePolicy.validateDraftWithdrawal(ver, cmd.expectedDraftRevision());

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "OPERATOR");
                var txRes = transactionRepository.withdrawDraft(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                cmd.expectedDraftRevision(), cmd.reason(), txActor, cmd.idempotencyKey(), reqHash, now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.WITHDRAWN, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public AnnouncementOperationResult withdrawPublished(ActorIdentity actor, WithdrawPublicationCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "VERIFIER");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("WITHDRAW", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.expectedVersionNumber()),
                                String.valueOf(cmd.expectedAggregateRevision()),
                                String.valueOf(cmd.expectedPublicationRevision()), cmd.reason());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "WITHDRAW", cmd.idempotencyKey(),
                                reqHash, now,
                                cmd.expectedVersionNumber(), VerificationStatus.VERIFIED, PublicationStatus.WITHDRAWN,
                                cmd.expectedAggregateRevision() + 1);
                if (replay.isPresent()) {
                        return replay.get();
                }

                Announcement ann = announcementRepository.findMeta(ctx.tenantId(), ctx.venueId(), cmd.announcementId())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
                CurrentPublicationItem curItem = currentPublicationRepository
                                .findCurrent(ctx.tenantId(), ctx.venueId(), cmd.announcementId())
                                .orElseThrow(() -> new BusinessConflictException(
                                                "No active CurrentPublication to withdraw"));
                AnnouncementVersion ver = announcementRepository
                                .findVersion(ctx.tenantId(), ctx.venueId(), cmd.announcementId(),
                                                cmd.expectedVersionNumber())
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

                lifecyclePolicy.validatePublishedWithdrawal(ver, currentDomain, cmd.expectedPublicationRevision(),
                                cmd.reason());

                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());
                boolean hasLock = policy.requiresSubjectLock(ann.category(), ann.subjectReference());

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "VERIFIER");
                var txRes = transactionRepository.withdrawPublished(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.expectedVersionNumber(),
                                cmd.expectedAggregateRevision(), cmd.expectedPublicationRevision(), cmd.reason(),
                                ctx.domainType().name(), ann.category().name(),
                                AnnouncementMapper.toEmbeddable(ann.subjectReference()), hasLock,
                                txActor, cmd.idempotencyKey(), reqHash, now);

                if (eventPublisher != null) {
                        try {
                                eventPublisher.publishEvent(new PublicFeedChangeEvent(
                                                ctx.tenantId(), ctx.venueId(), txRes.announcementId(), "WITHDRAWN", now));
                        } catch (Exception ignored) {
                                // SSE delivery failure must never affect authoritative withdrawal
                        }
                }

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.VERIFIED, PublicationStatus.WITHDRAWN,
                                txRes.revision(), txRes.idempotentReplay());
        }

        private Optional<AnnouncementOperationResult> checkReplay(
                        AuthorizedContext ctx, String op, String idempotencyKey, String reqHash, Instant now,
                        int versionNumber, VerificationStatus vStatus, PublicationStatus pStatus, long revision) {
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
                                                item.getResourceId(), versionNumber, vStatus, pStatus, revision, true));
                        }
                }
                return Optional.empty();
        }
}
