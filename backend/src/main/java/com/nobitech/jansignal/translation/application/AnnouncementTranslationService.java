package com.nobitech.jansignal.translation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.config.aws.AwsExceptionClassifier;
import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;
import com.nobitech.jansignal.translation.domain.LanguageDefinition;
import com.nobitech.jansignal.translation.domain.LanguageRegistry;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import com.nobitech.jansignal.translation.provider.AmazonTranslateProvider;
import com.nobitech.jansignal.translation.provider.TranslationProvider;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.services.translate.TranslateClient;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(prefix = "jansignal.aws.translate", name = "enabled", havingValue = "true")
public class AnnouncementTranslationService {

    private static final Logger log = LoggerFactory.getLogger(AnnouncementTranslationService.class);

    private final TranslationProvider translationProvider;
    private final AnnouncementTranslationRepository translationRepository;
    private final AnnouncementApplicationService announcementService;
    private final VenueAuthorizationService authorizationService;
    private final ConcurrentHashMap<String, Object> inFlightLocks = new ConcurrentHashMap<>();

    @Autowired
    public AnnouncementTranslationService(
            TranslateClient translateClient,
            AnnouncementTranslationRepository translationRepository,
            AnnouncementApplicationService announcementService,
            VenueAuthorizationService authorizationService) {
        this(
                new AmazonTranslateProvider(translateClient),
                translationRepository,
                announcementService,
                authorizationService);
    }

    public AnnouncementTranslationService(
            TranslationProvider translationProvider,
            AnnouncementTranslationRepository translationRepository,
            AnnouncementApplicationService announcementService,
            VenueAuthorizationService authorizationService) {
        this.translationProvider = translationProvider;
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
        LanguageDefinition target = normalizeAndValidateLanguage(targetLanguage);

        AnnouncementVersion version = announcementService.getVersion(actor, tenantId, venueId, announcementId, versionNumber);
        LanguageDefinition source = LanguageRegistry.findByCode(version.content().language())
                .orElseGet(() -> LanguageRegistry.requireByCode("en"));

        String fingerprint = version.contentFingerprint() == null ? "" : version.contentFingerprint();
        String lockKey = tenantId + "#" + venueId + "#" + announcementId + "#" + versionNumber + "#" + target.code();
        Object lock = inFlightLocks.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            try {
                Optional<AnnouncementTranslationRecord> existing =
                        translationRepository.findByVersionAndLanguage(tenantId, venueId, announcementId, versionNumber, target.code());
                if (existing.isPresent()
                        && existing.get().status() == TranslationStatus.TRANSLATED
                        && fingerprint.equals(existing.get().sourceFingerprint())) {
                    return existing.get();
                }

                Instant now = Instant.now();
                if (source.code().equals(target.code())) {
                    AnnouncementTranslationRecord identity = new AnnouncementTranslationRecord(
                            tenantId, venueId, announcementId, versionNumber, source.code(), target.code(), fingerprint,
                            version.content().title(), version.content().message(),
                            version.content().requiredAction(), version.content().location(),
                            TranslationStatus.TRANSLATED, null, now, now);
                    translationRepository.save(identity);
                    return identity;
                }

                if (!translationProvider.isAvailable() || !translationProvider.supports(source, target)) {
                    AnnouncementTranslationRecord unavailable = new AnnouncementTranslationRecord(
                            tenantId, venueId, announcementId, versionNumber, source.code(), target.code(), fingerprint,
                            null, null, null, null,
                            TranslationStatus.UNAVAILABLE,
                            "Amazon Translate does not support " + target.englishName() + " (" + target.code() + ").",
                            now, now);
                    translationRepository.save(unavailable);
                    return unavailable;
                }

                try {
                    String title = translateIfPresent(version.content().title(), source, target);
                    String message = translateIfPresent(version.content().message(), source, target);
                    String requiredAction = translateIfPresent(version.content().requiredAction(), source, target);
                    String location = translateIfPresent(version.content().location(), source, target);

                    AnnouncementTranslationRecord translated = new AnnouncementTranslationRecord(
                            tenantId, venueId, announcementId, versionNumber, source.code(), target.code(), fingerprint,
                            title, message, requiredAction, location,
                            TranslationStatus.TRANSLATED, null, now, now);
                    translationRepository.save(translated);
                    return translated;
                } catch (SdkException ex) {
                    var sanitized = AwsExceptionClassifier.sanitize("Translate", "TranslateText", ex);
                    log.warn("Amazon Translate failed: code={} classification={} requestId={}",
                            sanitized.errorCode(), sanitized.classification(), sanitized.requestId());
                    AnnouncementTranslationRecord unavailable = new AnnouncementTranslationRecord(
                            tenantId, venueId, announcementId, versionNumber, source.code(), target.code(), fingerprint,
                            null, null, null, null,
                            TranslationStatus.UNAVAILABLE,
                            "Translation temporarily unavailable (" + sanitized.errorCode() + ").",
                            now, now);
                    translationRepository.save(unavailable);
                    return unavailable;
                }
            } finally {
                inFlightLocks.remove(lockKey, lock);
            }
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
        LanguageDefinition target = normalizeAndValidateLanguage(targetLanguage);
        return translationRepository.findByVersionAndLanguage(tenantId, venueId, announcementId, versionNumber, target.code());
    }

    private String translateIfPresent(String text, LanguageDefinition source, LanguageDefinition target) {
        if (text == null || text.isBlank()) {
            return null;
        }
        return translationProvider.translate(text, source, target);
    }

    private static LanguageDefinition normalizeAndValidateLanguage(String language) {
        if (language == null || language.isBlank()) {
            throw new IllegalArgumentException("targetLanguage is required.");
        }
        return LanguageRegistry.requireByCode(language);
    }
}
