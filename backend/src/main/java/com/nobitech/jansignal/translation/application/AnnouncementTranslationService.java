package com.nobitech.jansignal.translation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.config.aws.AwsExceptionClassifier;
import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.translate.TranslateClient;
import software.amazon.awssdk.services.translate.model.TranslateTextRequest;

import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
@ConditionalOnProperty(prefix = "jansignal.aws.translate", name = "enabled", havingValue = "true")
public class AnnouncementTranslationService {

    private static final Logger log = LoggerFactory.getLogger(AnnouncementTranslationService.class);
    private static final Set<String> SUPPORTED_LANGUAGES = Set.of("en", "hi");

    private final TranslateClient translateClient;
    private final AnnouncementTranslationRepository translationRepository;
    private final AnnouncementApplicationService announcementService;
    private final VenueAuthorizationService authorizationService;

    public AnnouncementTranslationService(
            TranslateClient translateClient,
            AnnouncementTranslationRepository translationRepository,
            AnnouncementApplicationService announcementService,
            VenueAuthorizationService authorizationService) {
        this.translateClient = translateClient;
        this.translationRepository = translationRepository;
        this.announcementService = announcementService;
        this.authorizationService = authorizationService;
    }

    public AnnouncementTranslationRecord translateVersion(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            String announcementId,
            int versionNumber,
            String targetLanguage) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        String target = normalizeAndValidateLanguage(targetLanguage);

        AnnouncementVersion version = announcementService.getVersion(actor, tenantId, venueId, announcementId, versionNumber);
        String sourceLang = version.content().language() == null ? "en" : version.content().language().toLowerCase(Locale.ROOT);
        if (sourceLang.startsWith("en")) {
            sourceLang = "en";
        } else if (sourceLang.startsWith("hi")) {
            sourceLang = "hi";
        }

        String fingerprint = version.contentFingerprint() == null ? "" : version.contentFingerprint();
        Optional<AnnouncementTranslationRecord> existing =
                translationRepository.findByVersionAndLanguage(tenantId, venueId, announcementId, versionNumber, target);
        if (existing.isPresent()
                && existing.get().status() == TranslationStatus.TRANSLATED
                && fingerprint.equals(existing.get().sourceFingerprint())) {
            return existing.get();
        }

        Instant now = Instant.now();
        if (sourceLang.equals(target)) {
            AnnouncementTranslationRecord identity = new AnnouncementTranslationRecord(
                    tenantId, venueId, announcementId, versionNumber, sourceLang, target, fingerprint,
                    version.content().title(), version.content().message(),
                    version.content().requiredAction(), version.content().location(),
                    TranslationStatus.TRANSLATED, null, now, now);
            translationRepository.save(identity);
            return identity;
        }

        try {
            String title = translateIfPresent(version.content().title(), sourceLang, target);
            String message = translateIfPresent(version.content().message(), sourceLang, target);
            String requiredAction = translateIfPresent(version.content().requiredAction(), sourceLang, target);
            String location = translateIfPresent(version.content().location(), sourceLang, target);

            AnnouncementTranslationRecord translated = new AnnouncementTranslationRecord(
                    tenantId, venueId, announcementId, versionNumber, sourceLang, target, fingerprint,
                    title, message, requiredAction, location,
                    TranslationStatus.TRANSLATED, null, now, now);
            translationRepository.save(translated);
            return translated;
        } catch (SdkException ex) {
            var sanitized = AwsExceptionClassifier.sanitize("Translate", "TranslateText", ex);
            log.warn("Amazon Translate failed: code={} classification={} requestId={}",
                    sanitized.errorCode(), sanitized.classification(), sanitized.requestId());
            AnnouncementTranslationRecord unavailable = new AnnouncementTranslationRecord(
                    tenantId, venueId, announcementId, versionNumber, sourceLang, target, fingerprint,
                    null, null, null, null,
                    TranslationStatus.UNAVAILABLE,
                    "Translation temporarily unavailable (" + sanitized.errorCode() + ").",
                    now, now);
            translationRepository.save(unavailable);
            return unavailable;
        }
    }

    public Optional<AnnouncementTranslationRecord> getTranslation(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            String announcementId,
            int versionNumber,
            String targetLanguage) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        String target = normalizeAndValidateLanguage(targetLanguage);
        return translationRepository.findByVersionAndLanguage(tenantId, venueId, announcementId, versionNumber, target);
    }

    private String translateIfPresent(String text, String sourceLang, String targetLang) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return translateClient.translateText(TranslateTextRequest.builder()
                        .text(text)
                        .sourceLanguageCode(sourceLang)
                        .targetLanguageCode(targetLang)
                        .build())
                .translatedText();
    }

    private static String normalizeAndValidateLanguage(String language) {
        if (language == null || language.isBlank()) {
            throw new IllegalArgumentException("targetLanguage is required. Supported: en, hi.");
        }
        String normalized = language.trim().toLowerCase(Locale.ROOT);
        if (!SUPPORTED_LANGUAGES.contains(normalized)) {
            throw new IllegalArgumentException("Unsupported targetLanguage. Supported values: en, hi.");
        }
        return normalized;
    }
}
