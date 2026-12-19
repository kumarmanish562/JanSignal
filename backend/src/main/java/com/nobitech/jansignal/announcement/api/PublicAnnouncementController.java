package com.nobitech.jansignal.announcement.api;

import com.nobitech.jansignal.announcement.api.dto.response.PublicAnnouncementResponse;
import com.nobitech.jansignal.announcement.api.dto.response.PublicVenueResponse;
import com.nobitech.jansignal.announcement.application.PublicAnnouncementService;
import com.nobitech.jansignal.announcement.application.PublicFeedSseBroker;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.common.api.PageResponse;
import com.nobitech.jansignal.common.api.pagination.CursorCodec;
import com.nobitech.jansignal.translation.domain.LanguageRegistry;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

@RestController
@Validated
@RequestMapping("/api/v1/public/venues/{qrSlug}")
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class PublicAnnouncementController {

    private final PublicAnnouncementService publicAnnouncementService;
    private final CursorCodec cursorCodec;
    private final AnnouncementTranslationRepository translationRepository;
    private final PublicFeedSseBroker sseBroker;

    @Autowired
    public PublicAnnouncementController(
            PublicAnnouncementService publicAnnouncementService,
            CursorCodec cursorCodec,
            ObjectProvider<AnnouncementTranslationRepository> translationRepositoryProvider,
            ObjectProvider<PublicFeedSseBroker> sseBrokerProvider) {
        this(
                publicAnnouncementService,
                cursorCodec,
                translationRepositoryProvider.getIfAvailable(),
                sseBrokerProvider.getIfAvailable());
    }

    public PublicAnnouncementController(
            PublicAnnouncementService publicAnnouncementService,
            CursorCodec cursorCodec) {
        this.publicAnnouncementService = publicAnnouncementService;
        this.cursorCodec = cursorCodec;
        this.translationRepository = null;
        this.sseBroker = null;
    }

    public PublicAnnouncementController(
            PublicAnnouncementService publicAnnouncementService,
            CursorCodec cursorCodec,
            AnnouncementTranslationRepository translationRepository) {
        this(publicAnnouncementService, cursorCodec, translationRepository, null);
    }

    public PublicAnnouncementController(
            PublicAnnouncementService publicAnnouncementService,
            CursorCodec cursorCodec,
            AnnouncementTranslationRepository translationRepository,
            PublicFeedSseBroker sseBroker) {
        this.publicAnnouncementService = publicAnnouncementService;
        this.cursorCodec = cursorCodec;
        this.translationRepository = translationRepository;
        this.sseBroker = sseBroker;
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
            @RequestParam(required = false) String cursor,
            @RequestParam(defaultValue = "en") String lang) {
        var page = publicAnnouncementService.getPublicFeedPageByQr(qrSlug, limit, cursor, cursorCodec);
        List<PublicAnnouncementResponse> items = page.items()
                .stream()
                .map(pub -> toLocalizedPublicResponse(pub, lang))
                .toList();
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(new PageResponse<>(items, page.nextCursor()));
    }

    @GetMapping(value = "/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamVenueEvents(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug) {
        if (sseBroker == null) {
            throw new IllegalStateException("SSE streaming is not enabled.");
        }
        var venue = publicAnnouncementService.resolveActiveVenue(qrSlug);
        return sseBroker.subscribe(venue.getTenantId(), venue.getVenueId());
    }

    @GetMapping("/announcements/{announcementId}")
    public ResponseEntity<PublicAnnouncementResponse> getCurrentAnnouncement(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug,
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String announcementId,
            @RequestParam(defaultValue = "en") String lang) {
        CurrentPublication pub = publicAnnouncementService.getCurrentPublicationByQr(qrSlug, announcementId);
        PublicAnnouncementResponse response = toLocalizedPublicResponse(pub, lang);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(response);
    }

    private PublicAnnouncementResponse toLocalizedPublicResponse(CurrentPublication pub, String lang) {
        PublicAnnouncementResponse base = AnnouncementApiMapper.toPublicResponse(pub);
        if (translationRepository == null || lang == null || lang.isBlank()) {
            return base;
        }
        var targetOpt = LanguageRegistry.findByCode(lang);
        if (targetOpt.isEmpty() || targetOpt.get().code().equalsIgnoreCase(base.language())) {
            return base;
        }
        String targetCode = targetOpt.get().code();
        return translationRepository
                .findByVersionAndLanguage(pub.tenantId(), pub.venueId(), pub.announcementId(),
                        pub.publishedVersionNumber(), targetCode)
                .filter(tr -> tr.status() == TranslationStatus.TRANSLATED)
                .map(tr -> new PublicAnnouncementResponse(
                        base.announcementId(),
                        base.category(),
                        tr.translatedTitle() != null ? tr.translatedTitle() : base.title(),
                        tr.translatedMessage() != null ? tr.translatedMessage() : base.message(),
                        tr.translatedLocation() != null ? tr.translatedLocation() : base.location(),
                        base.scheduledTime(),
                        tr.translatedRequiredAction() != null ? tr.translatedRequiredAction() : base.requiredAction(),
                        base.priority(),
                        targetCode,
                        base.publishedVersionNumber(),
                        base.publicationRevision(),
                        base.domainAttributes(),
                        base.publishedAt(),
                        base.expiresAt()))
                .orElse(base);
    }
}
