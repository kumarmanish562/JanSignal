package com.nobitech.jansignal.announcement.application;

import com.nobitech.jansignal.announcement.application.command.CreateCorrectionCommand;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.EditDraftCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.announcement.lifecycle.AnnouncementLifecyclePolicy;
import com.nobitech.jansignal.announcement.persistence.AnnouncementItem;
import com.nobitech.jansignal.announcement.persistence.AnnouncementRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementTransactionRepository;
import com.nobitech.jansignal.announcement.persistence.AnnouncementVersionItem;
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
import com.nobitech.jansignal.common.persistence.PagedResult;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementApplicationService {

        private final VenueAuthorizationService authorizationService;
        private final AnnouncementRepository announcementRepository;
        private final AnnouncementTransactionRepository transactionRepository;
        private final IdempotencyRepository idempotencyRepository;
        private final DomainPolicyRegistry policyRegistry;
        private final AnnouncementLifecyclePolicy lifecyclePolicy;
        private final Clock clock;

        @Autowired
        public AnnouncementApplicationService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository) {
                this(authorizationService, announcementRepository, transactionRepository, idempotencyRepository,
                                new DomainPolicyRegistry(),
                                new AnnouncementLifecyclePolicy(new AnnouncementValidator()), Clock.systemUTC());
        }

        public AnnouncementApplicationService(
                        VenueAuthorizationService authorizationService,
                        AnnouncementRepository announcementRepository,
                        AnnouncementTransactionRepository transactionRepository,
                        IdempotencyRepository idempotencyRepository,
                        DomainPolicyRegistry policyRegistry,
                        AnnouncementLifecyclePolicy lifecyclePolicy,
                        Clock clock) {
                this.authorizationService = authorizationService;
                this.announcementRepository = announcementRepository;
                this.transactionRepository = transactionRepository;
                this.idempotencyRepository = idempotencyRepository;
                this.policyRegistry = policyRegistry;
                this.lifecyclePolicy = lifecyclePolicy;
                this.clock = clock;
        }

        public AnnouncementOperationResult createDraft(ActorIdentity actor, CreateDraftCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "OPERATOR");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("CREATE_DRAFT", ctx.tenantId(), ctx.venueId(),
                                cmd.category().name(), cmd.content().title(), cmd.content().message());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "CREATE_DRAFT", cmd.idempotencyKey(),
                                reqHash, now, 1, VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED, 1L);
                if (replay.isPresent()) {
                        return replay.get();
                }

                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());
                lifecyclePolicy.validateDraftCreation(policy, cmd.category(), cmd.subjectReference(), cmd.content(),
                                now);

                String announcementId = UUID.randomUUID().toString();
                AnnouncementContent c = cmd.content();
                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "OPERATOR");
                var txRes = transactionRepository.createInitialDraft(
                                ctx.tenantId(), ctx.venueId(), announcementId, ctx.domainType().name(),
                                cmd.category().name(), AnnouncementMapper.toEmbeddable(cmd.subjectReference()),
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                c.priority().name(), c.language(), c.domainAttributes(), c.expiresAt(),
                                txActor, cmd.idempotencyKey(), reqHash, now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public AnnouncementOperationResult editDraft(ActorIdentity actor, EditDraftCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "OPERATOR");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("EDIT_DRAFT", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.versionNumber()),
                                String.valueOf(cmd.expectedDraftRevision()),
                                cmd.content().title(), cmd.content().message());

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "EDIT_DRAFT", cmd.idempotencyKey(),
                                reqHash, now, cmd.versionNumber(), VerificationStatus.DRAFT,
                                PublicationStatus.NOT_PUBLISHED, cmd.expectedDraftRevision() + 1);
                if (replay.isPresent()) {
                        return replay.get();
                }

                Announcement ann = getAnnouncement(actor, cmd.tenantId(), cmd.venueId(), cmd.announcementId());
                AnnouncementVersion ver = getVersion(actor, cmd.tenantId(), cmd.venueId(), cmd.announcementId(),
                                cmd.versionNumber());
                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());

                lifecyclePolicy.validateDraftEdit(ver, cmd.expectedDraftRevision(), policy, ann.category(),
                                ann.subjectReference(), cmd.content(), now);

                AnnouncementContent c = cmd.content();
                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "OPERATOR");
                var txRes = transactionRepository.editDraft(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                cmd.expectedDraftRevision(),
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                c.priority().name(), c.domainAttributes(), c.expiresAt(),
                                txActor, cmd.idempotencyKey(), reqHash, now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public AnnouncementOperationResult createCorrection(ActorIdentity actor, CreateCorrectionCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "OPERATOR");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("ALLOC_VERSION", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.expectedAggregateRevision()),
                                cmd.content().title(), cmd.content().message());

                Announcement ann = getAnnouncement(actor, cmd.tenantId(), cmd.venueId(), cmd.announcementId());
                int nextVer = lifecyclePolicy.validateVersionAllocation(ann, cmd.expectedAggregateRevision());
                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());
                lifecyclePolicy.validateDraftCreation(policy, ann.category(), ann.subjectReference(), cmd.content(),
                                now);

                AnnouncementContent c = cmd.content();
                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "OPERATOR");
                var txRes = transactionRepository.allocateVersion(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), nextVer,
                                cmd.expectedAggregateRevision(),
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                ann.category().name(), c.priority().name(), c.language(), c.domainAttributes(),
                                c.expiresAt(),
                                txActor, cmd.idempotencyKey(), reqHash, now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public AnnouncementOperationResult submitForVerification(ActorIdentity actor, SubmitAnnouncementCommand cmd) {
                AuthorizedContext ctx = authorizationService.authorize(actor, cmd.tenantId(), cmd.venueId(),
                                "OPERATOR");
                Instant now = clock.instant();
                String reqHash = FingerprintUtils.requestFingerprint("SUBMIT", ctx.tenantId(), ctx.venueId(),
                                cmd.announcementId(), String.valueOf(cmd.versionNumber()),
                                String.valueOf(cmd.expectedDraftRevision()));

                Optional<AnnouncementOperationResult> replay = checkReplay(ctx, "SUBMIT", cmd.idempotencyKey(), reqHash,
                                now, cmd.versionNumber(), VerificationStatus.PENDING_VERIFICATION,
                                PublicationStatus.NOT_PUBLISHED, cmd.expectedDraftRevision());
                if (replay.isPresent()) {
                        return replay.get();
                }

                Announcement ann = getAnnouncement(actor, cmd.tenantId(), cmd.venueId(), cmd.announcementId());
                AnnouncementVersion ver = getVersion(actor, cmd.tenantId(), cmd.venueId(), cmd.announcementId(),
                                cmd.versionNumber());
                DomainPolicy policy = policyRegistry.resolve(ctx.domainType(), ctx.customDomainKey());

                lifecyclePolicy.validateSubmission(ver, cmd.expectedDraftRevision(), policy, ann.category(),
                                ann.subjectReference(), now);

                AnnouncementContent c = ver.content();
                String contentFp = FingerprintUtils.contentFingerprint(
                                c.title(), c.message(), c.location(), c.scheduledTime(), c.requiredAction(),
                                ann.category().name(), c.priority().name(), c.domainAttributes(),
                                AnnouncementMapper.toEmbeddable(ann.subjectReference()), c.expiresAt());

                var txActor = new AnnouncementTransactionRepository.ActorContext(actor.issuer(), actor.subject(),
                                ctx.membershipRevision(), "OPERATOR");
                var txRes = transactionRepository.submitForVerification(
                                ctx.tenantId(), ctx.venueId(), cmd.announcementId(), cmd.versionNumber(),
                                cmd.expectedDraftRevision(), contentFp,
                                txActor, cmd.idempotencyKey(), reqHash, now);

                return new AnnouncementOperationResult(
                                txRes.announcementId(), txRes.versionNumber(),
                                VerificationStatus.PENDING_VERIFICATION, PublicationStatus.NOT_PUBLISHED,
                                txRes.revision(), txRes.idempotentReplay());
        }

        public Announcement getAnnouncement(ActorIdentity actor, String tenantId, String venueId,
                        String announcementId) {
                authorizationService.authorize(actor, tenantId, venueId, "OPERATOR");
                AnnouncementItem item = announcementRepository.findMeta(tenantId, venueId, announcementId)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement not found"));
                return AnnouncementMapper.toDomain(item);
        }

        public AnnouncementVersion getVersion(ActorIdentity actor, String tenantId, String venueId,
                        String announcementId, int versionNumber) {
                authorizationService.authorize(actor, tenantId, venueId, "OPERATOR");
                AnnouncementVersionItem item = announcementRepository
                                .findVersion(tenantId, venueId, announcementId, versionNumber)
                                .orElseThrow(() -> new ResourceNotFoundException("Announcement version not found"));
                return AnnouncementMapper.toDomain(item);
        }

        public PagedResult<AnnouncementVersion> listVersionHistory(
                        ActorIdentity actor, String tenantId, String venueId, String announcementId,
                        boolean ascending, int limit, Map<String, AttributeValue> exclusiveStartKey) {
                authorizationService.authorize(actor, tenantId, venueId, "OPERATOR");
                PagedResult<AnnouncementVersionItem> page = announcementRepository.listVersionHistory(
                                tenantId, venueId, announcementId, ascending, limit, exclusiveStartKey);
                List<AnnouncementVersion> mapped = page.items().stream().map(AnnouncementMapper::toDomain).toList();
                return new PagedResult<>(mapped, page.lastEvaluatedKey());
        }

        public PagedResult<AnnouncementVersion> listPendingVerification(
                        ActorIdentity actor, String tenantId, String venueId,
                        int limit, Map<String, AttributeValue> exclusiveStartKey) {
                authorizationService.authorize(actor, tenantId, venueId, "VERIFIER");
                PagedResult<AnnouncementVersionItem> page = announcementRepository.listPendingVerification(
                                tenantId, venueId, limit, exclusiveStartKey);
                List<AnnouncementVersion> revalidated = page.items().stream()
                                .map(candidate -> announcementRepository.findVersion(tenantId, venueId,
                                                candidate.getAnnouncementId(), candidate.getVersionNumber()))
                                .flatMap(Optional::stream)
                                .map(AnnouncementMapper::toDomain)
                                .filter(v -> v.verificationStatus() == VerificationStatus.PENDING_VERIFICATION)
                                .toList();
                return new PagedResult<>(revalidated, page.lastEvaluatedKey());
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
