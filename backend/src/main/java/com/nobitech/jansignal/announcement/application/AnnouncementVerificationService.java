package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.RejectVersionCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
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
import com.nobitech.jansignal.auth.application.AuthorizedContext;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.common.persistence.FingerprintUtils;
import com.nobitech.jansignal.common.persistence.IdempotencyItem;
import com.nobitech.jansignal.common.persistence.IdempotencyRepository;
import com.nobitech.jansignal.reconciliation.application.ReconciliationApplicationService;
import com.nobitech.jansignal.reconciliation.application.ReconciliationWorkRecoveryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementVerificationService {

        private final VenueAuthorizationService authorizationService;
        private final AnnouncementRepository announcementRepository;
        private final AnnouncementTransactionRepository transactionRepository;
        private final IdempotencyRepository idempotencyRepository;
        private final AnnouncementLifecyclePolicy lifecyclePolicy;
        private final Clock clock;
        @Autowired(required = false)
        private ReconciliationApplicationService reconciliationApplicationService;
        @Autowired(required = false)
        private ReconciliationWorkRecoveryService reconciliationWorkRecoveryService;

        @Autowired
        public AnnouncementVerificationService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository) {
                this(authorizationService, announcementRepository, transactionRepository, idempotencyRepository,
                                new AnnouncementLifecyclePolicy(new AnnouncementValidator()), Clock.systemUTC());
        }

        public AnnouncementVerificationService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository,
                        AnnouncementLifecyclePolicy lifecyclePolicy,
                        Clock clock) {
                this.authorizationService = authorizationService;
                this.announcementRepository = announcementRepository;
                this.transactionRepository = transactionRepository;
                this.idempotencyRepository = idempotencyRepository;
                this.lifecyclePolicy = lifecyclePolicy;
                this.clock = clock;
        }

        public AnnouncementOperationResult verifyVersion(ActorIdentity actor, VerifyVersionCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "VERIFIER");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("VERIFY", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.versionNumber()),
                                cmd.expectedContentFingerprint());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "VERIFY", cmd.idempotencyKey(), reqHash,
                                now, cmd.versionNumber(), VerificationStatus.VERIFIED);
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

                AnnouncementContent c = ver.content();
                String computedFp = FingerprintUtils.contentFingerprint(
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                ann.category().name(), c.priority().name(), c.domainAttributes(),
                                AnnouncementMapper.toEmbeddable(ann.subjectReference()), c.expiresAt());

                if (!computedFp.equals(cmd.expectedContentFingerprint())) {
                        throw new BusinessConflictException(
                                        "Content fingerprint mismatch against authoritative frozen content");
                }

                lifecyclePolicy.validateVerification(ver, computedFp, actor);

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "VERIFIER");
                var txRes = transactionRepository.verifyVersion(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                computedFp, txActor, cmd.idempotencyKey(), reqHash, now);

                if (reconciliationWorkRecoveryService != null) {
                        String workId = DynamoDbKeyFactory.reconciliationWorkId(
                                        ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                        computedFp, "RECONCILE_VERIFIED_VERSION");
                        try {
                                reconciliationWorkRecoveryService.processWork(ctx.tenantId(), ctx.venueId(), workId);
                        } catch (RuntimeException ignored) {
                                // Verification and durable ReconciliationWorkItem are already committed atomically.
                        }
                } else if (reconciliationApplicationService != null) {
                        reconciliationApplicationService.reconcileVerifiedVersion(
                                        ann, ver, ctx.domainType(), ctx.customDomainKey(), now);
                }

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.VERIFIED, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public AnnouncementOperationResult rejectVersion(ActorIdentity actor, RejectVersionCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "VERIFIER");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("REJECT", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.versionNumber()), cmd.reason());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "REJECT", cmd.idempotencyKey(), reqHash,
                                now, cmd.versionNumber(), VerificationStatus.REJECTED);
                if (replay.isPresent()) {
                        return replay.get();
                }

                AnnouncementVersion ver = announcementRepository
                                .findVersion(ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber())
                                .map(AnnouncementMapper::toDomain)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement version not found"));

                lifecyclePolicy.validateRejection(ver, cmd.reason(), actor);

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "VERIFIER");
                var txRes = transactionRepository.rejectVersion(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                cmd.reason(), txActor, cmd.idempotencyKey(), reqHash, now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.REJECTED, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        private Optional<AnnouncementOperationResult> checkReplay(
                        AuthorizedContext ctx, String op, String idempotencyKey, String reqHash, Instant now,
                        int versionNumber, VerificationStatus vStatus) {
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
                                                item.getResourceId(), versionNumber, vStatus,
                                                PublicationStatus.NOT_PUBLISHED, 0L, true));
                        }
                }
                return Optional.empty();
        }
}
