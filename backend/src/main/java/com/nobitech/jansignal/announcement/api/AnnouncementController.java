package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.request.CreateAnnouncementRequest;
import com.nobitech.jansignal.announcement.api.dto.request.CreateCorrectionRequest;
import com.nobitech.jansignal.announcement.api.dto.request.EditDraftRequest;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementOperationResponse;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementResponse;
import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementVersionResponse;
import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import com.nobitech.jansignal.common.api.pagination.CursorContext;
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
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementController {

    private final AnnouncementApplicationService applicationService;
    private final AuthenticatedActorResolver actorResolver;
    private final CursorCodec cursorCodec;

    public AnnouncementController(
            AnnouncementApplicationService applicationService,
            AuthenticatedActorResolver actorResolver,
            CursorCodec cursorCodec) {
        this.applicationService = applicationService;
        this.actorResolver = actorResolver;
        this.cursorCodec = cursorCodec;
    }

    @PostMapping
    public ResponseEntity<AnnouncementOperationResponse> createAnnouncement(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody CreateAnnouncementRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var result = applicationService.createDraft(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, idempotencyKey, request));
        URI location = URI.create(String.format("/api/v1/operator/tenants/%s/venues/%s/announcements/%s",
                tenantId, venueId, result.announcementId()));
        return ResponseEntity.created(location).body(AnnouncementApiMapper.toResponse(result));
    }

    @GetMapping("/{announcementId}")
    public ResponseEntity<AnnouncementResponse> getAnnouncement(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var ann = applicationService.getAnnouncement(actor, tenantId, venueId, announcementId);
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(ann));
    }

    @GetMapping("/{announcementId}/versions/{version}")
    public ResponseEntity<AnnouncementVersionResponse> getVersion(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var ver = applicationService.getVersion(actor, tenantId, venueId, announcementId, version);
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(ver));
    }

    @PatchMapping("/{announcementId}/versions/{version}")
    public ResponseEntity<AnnouncementOperationResponse> editDraft(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) @Max(999_999) int version,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody EditDraftRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var result = applicationService.editDraft(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, version, idempotencyKey, request));
        return ResponseEntity.ok(AnnouncementApiMapper.toResponse(result));
    }

    @PostMapping("/{announcementId}/versions")
    public ResponseEntity<AnnouncementOperationResponse> createCorrection(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @RequestHeader("Idempotency-Key") @NotBlank @Size(max = ApiValidationLimits.MAX_IDEMPOTENCY_KEY_LENGTH)
            @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String idempotencyKey,
            @Valid @RequestBody CreateCorrectionRequest request,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        var result = applicationService.createCorrection(actor,
                AnnouncementApiMapper.toCommand(tenantId, venueId, announcementId, idempotencyKey, request));
        URI location = URI.create(String.format("/api/v1/operator/tenants/%s/venues/%s/announcements/%s/versions/%d",
                tenantId, venueId, result.announcementId(), result.versionNumber()));
        return ResponseEntity.created(location).body(AnnouncementApiMapper.toResponse(result));
    }

    @GetMapping("/{announcementId}/versions")
    public ResponseEntity<PageResponse<AnnouncementVersionResponse>> listVersionHistory(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApiValidationLimits.MAX_PAGE_SIZE) int limit,
            @RequestParam(required = false) String cursor,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        CursorContext ctx = CursorContext.versionHistory(tenantId, venueId, announcementId);
        var startKey = cursorCodec.decode(cursor, ctx);
        var page = applicationService.listVersionHistory(actor, tenantId, venueId, announcementId, false, limit, startKey);
        var items = page.items().stream().map(AnnouncementApiMapper::toResponse).toList();
        String nextCursor = cursorCodec.encode(page.lastEvaluatedKey(), ctx);
        return ResponseEntity.ok(new PageResponse<>(items, nextCursor));
    }
}
