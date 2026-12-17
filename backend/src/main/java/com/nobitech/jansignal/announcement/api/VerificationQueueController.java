package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.response.AnnouncementVersionResponse;
import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import com.nobitech.jansignal.common.api.pagination.CursorContext;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/verification-queue")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class VerificationQueueController {

    private final AnnouncementApplicationService applicationService;
    private final AuthenticatedActorResolver actorResolver;
    private final CursorCodec cursorCodec;

    public VerificationQueueController(
            AnnouncementApplicationService applicationService,
            AuthenticatedActorResolver actorResolver,
            CursorCodec cursorCodec) {
        this.applicationService = applicationService;
        this.actorResolver = actorResolver;
        this.cursorCodec = cursorCodec;
    }

    @GetMapping
    public ResponseEntity<PageResponse<AnnouncementVersionResponse>> listPending(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApiValidationLimits.MAX_PAGE_SIZE) int limit,
            @RequestParam(required = false) String cursor,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        CursorContext ctx = CursorContext.protectedQueue("VERIFICATION_QUEUE", tenantId, venueId);
        var startKey = cursorCodec.decode(cursor, ctx);
        var page = applicationService.listPendingVerification(actor, tenantId, venueId, limit, startKey);
        List<AnnouncementVersionResponse> items = page.items().stream()
                .map(AnnouncementApiMapper::toResponse)
                .toList();
        String nextCursor = cursorCodec.encode(page.lastEvaluatedKey(), ctx);
        return ResponseEntity.ok(new PageResponse<>(items, nextCursor));
    }
}
