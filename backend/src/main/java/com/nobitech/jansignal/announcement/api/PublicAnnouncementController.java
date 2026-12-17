package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.response.PublicAnnouncementResponse;
import com.nobitech.jansignal.announcement.api.dto.response.PublicVenueResponse;
import com.nobitech.jansignal.announcement.application.PublicAnnouncementService;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/v1/public/venues/{qrSlug}")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class PublicAnnouncementController {

    private final PublicAnnouncementService publicAnnouncementService;
    private final CursorCodec cursorCodec;

    public PublicAnnouncementController(
            PublicAnnouncementService publicAnnouncementService,
            CursorCodec cursorCodec) {
        this.publicAnnouncementService = publicAnnouncementService;
        this.cursorCodec = cursorCodec;
    }

    @GetMapping
    public ResponseEntity<PublicVenueResponse> getPublicVenue(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug) {
        PublicVenueResponse response = AnnouncementApiMapper.toPublicVenueResponse(
                publicAnnouncementService.getPublicVenueByQr(qrSlug));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    @GetMapping("/announcements")
    public ResponseEntity<PageResponse<PublicAnnouncementResponse>> getPublicFeed(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug,
            @RequestParam(defaultValue = "20") @Min(1) @Max(ApiValidationLimits.MAX_PAGE_SIZE) int limit,
            @RequestParam(required = false) String cursor) {
        var page = publicAnnouncementService.getPublicFeedPageByQr(qrSlug, limit, cursor, cursorCodec);
        List<PublicAnnouncementResponse> items = page.items()
                .stream()
                .map(AnnouncementApiMapper::toPublicResponse)
                .toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new PageResponse<>(items, page.nextCursor()));
    }

    @GetMapping("/announcements/{announcementId}")
    public ResponseEntity<PublicAnnouncementResponse> getCurrentAnnouncement(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug,
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String announcementId) {
        PublicAnnouncementResponse response = AnnouncementApiMapper.toPublicResponse(
                publicAnnouncementService.getCurrentPublicationByQr(qrSlug, announcementId));
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }
}
