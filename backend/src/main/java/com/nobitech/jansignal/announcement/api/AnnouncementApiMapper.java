package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.request.AnnouncementContentRequestDto;
import com.nobitech.jansignal.announcement.api.dto.request.CreateAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.CreateCorrectionRequest;
import com.nobitech.jansignal.announcement.api.dto.request.EditDraftRequest;
import com.nobitech.jansignal.announcement.api.dto.request.PublishAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.RejectVersionRequest;
import com.nobitech.jansignal.announcement.api.dto.request.SubjectRequestDto;
import com.nobitech.jansignal.announcement.api.dto.request.SubmitAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.SupersedePublicationRequest;
import com.nobitech.jansignal.announcement.api.dto.request.VerifyVersionRequest;
import com.nobitech.jansignal.announcement.api.dto.request.WithdrawDraftRequest;
import com.nobitech.jansignal.announcement.api.dto.request.WithdrawPublicationRequest;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementOperationResponse;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementResponse;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementVersionResponse;
import com.nobitech.jansignal.announcement.api.dto.response.PublicAnnouncementResponse;
import com.nobitech.jansignal.announcement.api.dto.response.PublicVenueResponse;
import com.nobitech.jansignal.announcement.application.PublicAnnouncementService;
import com.nobitech.jansignal.announcement.application.command.CreateCorrectionCommand;
import com.nobitech.jansignal.announcement.application.command.CreateDraftCommand;
import com.nobitech.jansignal.announcement.application.command.EditDraftCommand;
import com.nobitech.jansignal.announcement.application.command.PublishAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.RejectVersionCommand;
import com.nobitech.jansignal.announcement.application.command.SubmitAnnouncementCommand;
import com.nobitech.jansignal.announcement.application.command.SupersedePublicationCommand;
import com.nobitech.jansignal.announcement.application.command.VerifyVersionCommand;
import com.nobitech.jansignal.announcement.application.command.WithdrawDraftCommand;
import com.nobitech.jansignal.announcement.application.command.WithdrawPublicationCommand;
import com.nobitech.jansignal.announcement.application.result.AnnouncementOperationResult;
import com.nobitech.jansignal.announcement.domain.Announcement;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.publication.domain.CurrentPublication;

public final class AnnouncementApiMapper {

    private AnnouncementApiMapper() {
    }

    public static SubjectReference toDomain(SubjectRequestDto dto) {
        if (dto == null) {
            return null;
        }
        return new SubjectReference(dto.subjectType(), dto.subjectIdentifier(), dto.occurrenceKey(),
                dto.displayLabel());
    }

    public static AnnouncementContent toDomain(AnnouncementContentRequestDto dto) {
        return new AnnouncementContent(
                dto.title(), dto.message(), dto.location(), dto.scheduledTime(),
                dto.requiredAction(), dto.priority(), dto.sourceLanguage(),
                dto.domainAttributes(), dto.expiresAt());
    }

    public static CreateDraftCommand toCommand(String tenantId, String venueId, String idempotencyKey,
            CreateAnnouncementRequest req) {
        return new CreateDraftCommand(tenantId, venueId, req.category(), toDomain(req.subject()),
                toDomain(req.content()), idempotencyKey);
    }

    public static EditDraftCommand toCommand(String tenantId, String venueId, String announcementId, int versionNumber,
            String idempotencyKey, EditDraftRequest req) {
        return new EditDraftCommand(tenantId, venueId, announcementId, versionNumber, req.expectedDraftRevision(),
                toDomain(req.content()), idempotencyKey);
    }

    public static CreateCorrectionCommand toCommand(String tenantId, String venueId, String announcementId,
            String idempotencyKey, CreateCorrectionRequest req) {
        return new CreateCorrectionCommand(tenantId, venueId, announcementId, req.expectedAggregateRevision(),
                toDomain(req.content()), idempotencyKey);
    }

    public static SubmitAnnouncementCommand toCommand(String tenantId, String venueId, String announcementId,
            int versionNumber, String idempotencyKey, SubmitAnnouncementRequest req) {
        return new SubmitAnnouncementCommand(tenantId, venueId, announcementId, versionNumber,
                req.expectedDraftRevision(), idempotencyKey);
    }

    public static WithdrawDraftCommand toCommand(
            String tenantId, String venueId, String announcementId, int versionNumber,
            String idempotencyKey, WithdrawDraftRequest req) {
        return new WithdrawDraftCommand(
                tenantId, venueId, announcementId, versionNumber,
                req.expectedDraftRevision(), req.reason(), idempotencyKey);
    }

    public static WithdrawPublicationCommand toCommand(
            String tenantId, String venueId, String announcementId, int expectedVersionNumber,
            String idempotencyKey, WithdrawPublicationRequest req) {
        return new WithdrawPublicationCommand(
                tenantId, venueId, announcementId, expectedVersionNumber,
                req.expectedAggregateRevision(), req.expectedPublicationRevision(),
                req.reason(), idempotencyKey);
    }

    public static AnnouncementOperationResponse toResponse(AnnouncementOperationResult res) {
        return new AnnouncementOperationResponse(
                res.announcementId(), res.versionNumber(), res.verificationStatus(),
                res.publicationStatus(), res.revision(), res.idempotentReplay());
    }

    public static VerifyVersionCommand toCommand(String tenantId, String venueId, String announcementId, int versionNumber, String idempotencyKey, VerifyVersionRequest req) {
        return new VerifyVersionCommand(tenantId, venueId, announcementId, versionNumber, req.expectedContentFingerprint(), idempotencyKey);
    }

    public static RejectVersionCommand toCommand(String tenantId, String venueId, String announcementId, int versionNumber, String idempotencyKey, RejectVersionRequest req) {
        return new RejectVersionCommand(tenantId, venueId, announcementId, versionNumber, req.reason(), idempotencyKey);
    }

    public static PublishAnnouncementCommand toCommand(String tenantId, String venueId, String announcementId, int versionNumber, String idempotencyKey, PublishAnnouncementRequest req) {
        return new PublishAnnouncementCommand(tenantId, venueId, announcementId, versionNumber, req.expectedAggregateRevision(), idempotencyKey);
    }

    public static SupersedePublicationCommand toCommand(String tenantId, String venueId, String announcementId, int newVersionNumber, String idempotencyKey, SupersedePublicationRequest req) {
        return new SupersedePublicationCommand(tenantId, venueId, announcementId, newVersionNumber, req.expectedAggregateRevision(), req.expectedPublicationRevision(), req.reconciliationId(), idempotencyKey);
    }

    public static AnnouncementResponse toResponse(Announcement ann) {
        return new AnnouncementResponse(
                ann.announcementId(), ann.tenantId(), ann.venueId(), ann.domainType(),
                ann.category(), ann.subjectReference(), ann.latestCreatedVersion(),
                ann.latestVerifiedVersion(), ann.currentlyPublishedVersion(),
                ann.aggregateRevision(), ann.publicationSequence(),
                ann.createdAt(), ann.updatedAt());
    }

    public static AnnouncementVersionResponse toResponse(AnnouncementVersion ver) {
        AnnouncementContent c = ver.content();
        return new AnnouncementVersionResponse(
                ver.announcementId(), ver.versionNumber(), c.title(), c.message(),
                c.location(), c.scheduledTime(), c.requiredAction(), c.priority(),
                c.language(), c.domainAttributes(), ver.verificationStatus(),
                ver.publicationStatus(), ver.contentFingerprint(), ver.draftRevision(),
                c.expiresAt(), ver.createdAt());
    }

    public static PublicAnnouncementResponse toPublicResponse(CurrentPublication pub) {
        AnnouncementContent c = pub.content();
        return new PublicAnnouncementResponse(
                pub.announcementId(), pub.category(), c.title(), c.message(),
                c.location(), c.scheduledTime(), c.requiredAction(), c.priority(),
                c.language(), pub.publishedVersionNumber(), pub.publicationRevision(),
                c.domainAttributes(), pub.publishedAt(), c.expiresAt());
    }

    public static PublicVenueResponse toPublicVenueResponse(PublicAnnouncementService.PublicVenueInfo info) {
        return new PublicVenueResponse(
                info.venueName(), info.domainType(), info.qrSlug(), info.supportedLanguages());
    }
}
