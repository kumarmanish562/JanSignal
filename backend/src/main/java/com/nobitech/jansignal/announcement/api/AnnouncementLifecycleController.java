package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.request.PublishAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.RejectVersionRequest;
import com.nobitech.jansignal.announcement.api.dto.request.SubmitAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.SupersedePublicationRequest;
import com.nobitech.jansignal.announcement.api.dto.request.VerifyVersionRequest;
import com.nobitech.jansignal.announcement.api.dto.request.WithdrawDraftRequest;
import com.nobitech.jansignal.announcement.api.dto.request.WithdrawPublicationRequest;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementOperationResponse;
import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementPublicationService;
import com.nobitech.jansignal.announcement.application.AnnouncementVerificationService;
import com.nobitech.jansignal.announcement.application.AnnouncementWithdrawalService;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementLifecycleController {

    private final AnnouncementApplicationService applicationService;
    private final AnnouncementVerificationService verificationService;
    private final AnnouncementPublicationService publicationService;
    private final AnnouncementWithdrawalService withdrawalService;
    private final AuthenticatedActorResolver actorResolver;

    public AnnouncementLifecycleController(
            AnnouncementApplicationService applicationService,
            AnnouncementVerificationService verificationService,
            AnnouncementPublicationService publicationService,
            AnnouncementWithdrawalService withdrawalService,
            AuthenticatedActorResolver actorResolver) {
        this.applicationService = applicationService;
        this.verificationService = verificationService;
        this.publicationService = publicationService;
        this.withdrawalService = withdrawalService;
        this.actorResolver = actorResolver;
    }

    @PostMapping("/{announcementId}/versions/{version}/submit")
    public ResponseEntity<AnnouncementOperationResponse> submit(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody SubmitAnnouncementRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = applicationService.submitForVerification(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }

    @PostMapping("/{announcementId}/versions/{version}/verify")
    public ResponseEntity<AnnouncementOperationResponse> verify(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody VerifyVersionRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = verificationService.verifyVersion(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }

    @PostMapping("/{announcementId}/versions/{version}/reject")
    public ResponseEntity<AnnouncementOperationResponse> reject(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody RejectVersionRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = verificationService.rejectVersion(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }

    @PostMapping("/{announcementId}/versions/{version}/publish")
    public ResponseEntity<AnnouncementOperationResponse> publish(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody PublishAnnouncementRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = publicationService.publishInitial(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }

    @PostMapping("/{announcementId}/versions/{version}/supersede")
    public ResponseEntity<AnnouncementOperationResponse> supersede(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody SupersedePublicationRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = publicationService.supersedePublication(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }

    @PostMapping("/{announcementId}/versions/{version}/withdraw-draft")
    public ResponseEntity<AnnouncementOperationResponse> withdrawDraft(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody WithdrawDraftRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = withdrawalService.withdrawDraft(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }

    @PostMapping("/{announcementId}/versions/{version}/withdraw")
    public ResponseEntity<AnnouncementOperationResponse> withdrawPublished(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody WithdrawPublicationRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var res = withdrawalService.withdrawPublished(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(res));
    }
}
