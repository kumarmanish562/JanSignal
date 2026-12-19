package com.nobitech.jansignal.speech.api;

import com.nobitech.jansignal.auth.api.AuthenticatedActorResolver;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.api.ApiValidationLimits;
import com.nobitech.jansignal.speech.application.SpeechSynthesisService;
import com.nobitech.jansignal.speech.domain.AnnouncementSpeechRecord;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@Validated
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class AnnouncementSpeechController {

    private final SpeechSynthesisService speechService;
    private final AuthenticatedActorResolver actorResolver;

    public AnnouncementSpeechController(
            SpeechSynthesisService speechService,
            AuthenticatedActorResolver actorResolver) {
        this.speechService = speechService;
        this.actorResolver = actorResolver;
    }

    @PostMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}/speech")
    public ResponseEntity<SpeechStatusResponse> synthesize(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) int version,
            @RequestParam(defaultValue = "en") @NotBlank String targetLanguage,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        AnnouncementSpeechRecord record = speechService.synthesizeVersionSpeech(
                actor, tenantId, venueId, announcementId, version, targetLanguage);
        return ResponseEntity.ok(SpeechStatusResponse.from(record));
    }

    @GetMapping("/api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}/speech/{targetLanguage}")
    public ResponseEntity<SpeechStatusResponse> getOperatorStatus(
            @PathVariable @NotBlank @Size(max = 36) String tenantId,
            @PathVariable @NotBlank @Size(max = 36) String venueId,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @PathVariable @Min(1) int version,
            @PathVariable @NotBlank String targetLanguage,
            Authentication authentication) {
        ActorIdentity actor = actorResolver.resolve(authentication);
        return speechService.getOperatorSpeechStatus(actor, tenantId, venueId, announcementId, version, targetLanguage)
                .map(r -> ResponseEntity.ok(SpeechStatusResponse.from(r)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/api/v1/public/venues/{qrSlug}/announcements/{announcementId}/audio/status")
    public ResponseEntity<SpeechStatusResponse> getPublicAudioStatus(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @RequestParam(defaultValue = "en") @NotBlank String lang) {
        AnnouncementSpeechRecord record = speechService.getPublicSpeechStatus(qrSlug, announcementId, lang);
        return ResponseEntity.ok()
                .cacheControl(CacheControl.noStore())
                .body(SpeechStatusResponse.from(record));
    }

    @GetMapping(value = "/api/v1/public/venues/{qrSlug}/announcements/{announcementId}/audio", produces = "audio/mpeg")
    public ResponseEntity<byte[]> streamPublicAudio(
            @PathVariable @NotBlank @Size(max = 64) @Pattern(regexp = ApiValidationLimits.IDEMPOTENCY_KEY_PATTERN) String qrSlug,
            @PathVariable @NotBlank @Size(max = 36) String announcementId,
            @RequestParam(defaultValue = "en") @NotBlank String lang) {
        byte[] bytes = speechService.loadPublicAudioBytes(qrSlug, announcementId, lang);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("audio/mpeg"))
                .cacheControl(CacheControl.noStore())
                .body(bytes);
    }

    public record SpeechStatusResponse(
            String announcementId,
            int versionNumber,
            String language,
            String voiceId,
            String engine,
            String status,
            String failureReason,
            Instant updatedAt) {

        static SpeechStatusResponse from(AnnouncementSpeechRecord r) {
            return new SpeechStatusResponse(
                    r.announcementId(),
                    r.versionNumber(),
                    r.language(),
                    r.voiceId(),
                    r.engine(),
                    r.status().name(),
                    r.failureReason(),
                    r.updatedAt());
        }
    }
}
