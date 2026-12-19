package com.nobitech.jansignal.translation.api;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.translation.api.dto.response.TranslationResponse;
import com.nobitech.jansignal.translation.application.AnnouncementTranslationService;
import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Validated
@RequestMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}")
@ConditionalOnProperty(prefix = "jansignal.aws.translate", name = "enabled", havingValue = "true")
public class TranslationController {

    private final AnnouncementTranslationService translationService;
    private final AuthenticatedActorResolver actorResolver;

    public TranslationController(
            AnnouncementTranslationService translationService,
            AuthenticatedActorResolver actorResolver) {
        this.translationService = translationService;
        this.actorResolver = actorResolver;
    }

    @PostMapping("/translate")
    public ResponseEntity<TranslationResponse> translate(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) int version,
            @RequestParam(defaultValue = "hi") @NotBlank String targetLanguage,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        AnnouncementTranslationRecord record = translationService.translateVersion(
                actor, tenantId, venueId, announcementId, version, targetLanguage);
        return ResponseEntity.ok(TranslationResponse.from(record));
    }

    @GetMapping("/translations/{targetLanguage}")
    public ResponseEntity<TranslationResponse> getTranslation(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) int version,
            @PathVariable @NotBlank String targetLanguage,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return translationService.getTranslation(actor, tenantId, venueId, announcementId, version, targetLanguage)
                .map(r -> ResponseEntity.ok(TranslationResponse.from(r)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}
