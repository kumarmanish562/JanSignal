package com.nobitech.jansignal.speech.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.PublicAnnouncementService;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.config.aws.AwsExceptionClassifier;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.speech.domain.AnnouncementSpeechRecord;
import com.nobitech.jansignal.speech.domain.SpeechSynthesisStatus;
import com.nobitech.jansignal.speech.domain.VoiceCapability;
import com.nobitech.jansignal.speech.domain.VoiceCapabilityRegistry;
import com.nobitech.jansignal.speech.persistence.AnnouncementSpeechRepository;
import com.nobitech.jansignal.speech.provider.AmazonPollySpeechProvider;
import com.nobitech.jansignal.speech.provider.SpeechSynthesisProvider;
import com.nobitech.jansignal.translation.domain.LanguageRegistry;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.polly.PollyClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.NoSuchKeyException;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.ServerSideEncryption;

import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class SpeechSynthesisService {

    private static final Logger log = LoggerFactory.getLogger(SpeechSynthesisService.class);
    private static final int DEFAULT_MAX_CHARACTERS = 1500;

    private final SpeechSynthesisProvider speechProvider;
    private final S3Client s3Client;
    private final AwsServicesProperties awsProperties;
    private final AnnouncementSpeechRepository speechRepository;
    private final AnnouncementTranslationRepository translationRepository;
    private final AnnouncementApplicationService announcementService;
    private final PublicAnnouncementService publicAnnouncementService;
    private final VenueAuthorizationService authorizationService;
    private final ConcurrentHashMap<String, Object> inFlightLocks = new ConcurrentHashMap<>();

    @Autowired
    public SpeechSynthesisService(
            ObjectProvider<PollyClient> pollyClientProvider,
            ObjectProvider<S3Client> s3ClientProvider,
            AwsServicesProperties awsProperties,
            AnnouncementSpeechRepository speechRepository,
            AnnouncementTranslationRepository translationRepository,
            AnnouncementApplicationService announcementService,
            PublicAnnouncementService publicAnnouncementService,
            VenueAuthorizationService authorizationService) {
        this(
                new AmazonPollySpeechProvider(pollyClientProvider.getIfAvailable()),
                s3ClientProvider.getIfAvailable(),
                awsProperties,
                speechRepository,
                translationRepository,
                announcementService,
                publicAnnouncementService,
                authorizationService);
    }

    public SpeechSynthesisService(
            SpeechSynthesisProvider speechProvider,
            S3Client s3Client,
            AwsServicesProperties awsProperties,
            AnnouncementSpeechRepository speechRepository,
            AnnouncementTranslationRepository translationRepository,
            AnnouncementApplicationService announcementService,
            PublicAnnouncementService publicAnnouncementService,
            VenueAuthorizationService authorizationService) {
        this.speechProvider = speechProvider;
        this.s3Client = s3Client;
        this.awsProperties = awsProperties;
        this.speechRepository = speechRepository;
        this.translationRepository = translationRepository;
        this.announcementService = announcementService;
        this.publicAnnouncementService = publicAnnouncementService;
        this.authorizationService = authorizationService;
    }

    public AnnouncementSpeechRecord synthesizeVersionSpeech(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            String announcementId,
            int versionNumber,
            String targetLanguage) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        String lang = LanguageRegistry.requireByCode(targetLanguage).code();
        AnnouncementVersion version = announcementService.getVersion(actor, tenantId, venueId, announcementId, versionNumber);

        if (version.verificationStatus() != VerificationStatus.VERIFIED) {
            throw new BusinessConflictException("Speech synthesis is only permitted for VERIFIED announcements.");
        }

        String fingerprint = version.contentFingerprint() == null ? "" : version.contentFingerprint();
        Instant now = Instant.now();

        Optional<VoiceCapability> voiceOpt = VoiceCapabilityRegistry.findForLanguage(lang);
        if (voiceOpt.isEmpty()) {
            AnnouncementSpeechRecord unsupported = new AnnouncementSpeechRecord(
                    tenantId, venueId, announcementId, versionNumber, lang,
                    null, null, fingerprint, null,
                    SpeechSynthesisStatus.UNSUPPORTED_VOICE,
                    "Amazon Polly does not support speech synthesis for language: " + lang,
                    now, now);
            speechRepository.save(unsupported);
            return unsupported;
        }

        VoiceCapability voice = voiceOpt.get();
        String lockKey = tenantId + "#" + venueId + "#" + announcementId + "#" + versionNumber + "#" + lang;
        Object lock = inFlightLocks.computeIfAbsent(lockKey, k -> new Object());
        synchronized (lock) {
            try {
                Optional<AnnouncementSpeechRecord> existing =
                        speechRepository.findByVersionAndLanguage(tenantId, venueId, announcementId, versionNumber, lang);
                if (existing.isPresent()
                        && existing.get().status() == SpeechSynthesisStatus.READY
                        && fingerprint.equals(existing.get().sourceFingerprint())
                        && voice.voiceId().equals(existing.get().voiceId())) {
                    return existing.get();
                }

                String textToSpeak = resolveVerifiedText(tenantId, venueId, announcementId, version, lang, fingerprint);
                if (textToSpeak.isBlank()) {
                    throw new IllegalArgumentException("No verified text available for speech synthesis.");
                }
                int maxChars = awsProperties != null ? awsProperties.getPolly().getMaxCharacters() : DEFAULT_MAX_CHARACTERS;
                if (textToSpeak.length() > maxChars) {
                    textToSpeak = textToSpeak.substring(0, maxChars);
                }

                if (speechProvider == null || !speechProvider.isAvailable() || s3Client == null || !awsProperties.getS3().isEnabled()) {
                    AnnouncementSpeechRecord unavailable = new AnnouncementSpeechRecord(
                            tenantId, venueId, announcementId, versionNumber, lang,
                            voice.voiceId(), voice.engine(), fingerprint, null,
                            SpeechSynthesisStatus.UNAVAILABLE,
                            "Amazon Polly speech synthesis is currently disabled.",
                            now, now);
                    speechRepository.save(unavailable);
                    return unavailable;
                }

                String s3Key = buildS3Key(tenantId, venueId, announcementId, versionNumber, lang);
                try {
                    byte[] mp3 = speechProvider.synthesizeMp3(textToSpeak, voice);
                    s3Client.putObject(
                            PutObjectRequest.builder()
                                    .bucket(awsProperties.getS3().getAudioBucket())
                                    .key(s3Key)
                                    .contentType("audio/mpeg")
                                    .serverSideEncryption(ServerSideEncryption.AES256)
                                    .build(),
                            RequestBody.fromBytes(mp3));

                    AnnouncementSpeechRecord ready = new AnnouncementSpeechRecord(
                            tenantId, venueId, announcementId, versionNumber, lang,
                            voice.voiceId(), voice.engine(), fingerprint, s3Key,
                            SpeechSynthesisStatus.READY, null, now, now);
                    speechRepository.save(ready);
                    return ready;
                } catch (SdkException ex) {
                    var sanitized = AwsExceptionClassifier.sanitize("PollyOrS3", "SynthesizeSpeech", ex);
                    log.warn("Speech synthesis failed: code={} classification={} requestId={}",
                            sanitized.errorCode(), sanitized.classification(), sanitized.requestId());
                    AnnouncementSpeechRecord unavailable = new AnnouncementSpeechRecord(
                            tenantId, venueId, announcementId, versionNumber, lang,
                            voice.voiceId(), voice.engine(), fingerprint, null,
                            SpeechSynthesisStatus.UNAVAILABLE,
                            "Speech synthesis temporarily unavailable (" + sanitized.errorCode() + ").",
                            now, now);
                    speechRepository.save(unavailable);
                    return unavailable;
                }
            } finally {
                inFlightLocks.remove(lockKey, lock);
            }
        }
    }

    public Optional<AnnouncementSpeechRecord> getOperatorSpeechStatus(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            String announcementId,
            int versionNumber,
            String targetLanguage) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        String lang = LanguageRegistry.requireByCode(targetLanguage).code();
        return speechRepository.findByVersionAndLanguage(tenantId, venueId, announcementId, versionNumber, lang);
    }

    public AnnouncementSpeechRecord getPublicSpeechStatus(String qrSlug, String announcementId, String targetLanguage) {
        String lang = LanguageRegistry.requireByCode(targetLanguage).code();
        CurrentPublication current = publicAnnouncementService.getCurrentPublicationByQr(qrSlug, announcementId);
        Optional<VoiceCapability> voiceOpt = VoiceCapabilityRegistry.findForLanguage(lang);
        if (voiceOpt.isEmpty()) {
            return new AnnouncementSpeechRecord(
                    current.tenantId(), current.venueId(), current.announcementId(),
                    current.publishedVersionNumber(), lang, null, null,
                    current.sourceContentFingerprint(), null,
                    SpeechSynthesisStatus.UNSUPPORTED_VOICE,
                    "Voice playback is not supported for " + lang,
                    Instant.now(), Instant.now());
        }
        return speechRepository
                .findByVersionAndLanguage(current.tenantId(), current.venueId(), current.announcementId(),
                        current.publishedVersionNumber(), lang)
                .filter(r -> r.status() == SpeechSynthesisStatus.READY)
                .orElseGet(() -> new AnnouncementSpeechRecord(
                        current.tenantId(), current.venueId(), current.announcementId(),
                        current.publishedVersionNumber(), lang,
                        voiceOpt.get().voiceId(), voiceOpt.get().engine(),
                        current.sourceContentFingerprint(), null,
                        SpeechSynthesisStatus.UNAVAILABLE,
                        "Audio not generated for this announcement version.",
                        Instant.now(), Instant.now()));
    }

    public byte[] loadPublicAudioBytes(String qrSlug, String announcementId, String targetLanguage) {
        String lang = LanguageRegistry.requireByCode(targetLanguage).code();
        CurrentPublication current = publicAnnouncementService.getCurrentPublicationByQr(qrSlug, announcementId);
        AnnouncementSpeechRecord record = speechRepository
                .findByVersionAndLanguage(current.tenantId(), current.venueId(), current.announcementId(),
                        current.publishedVersionNumber(), lang)
                .filter(r -> r.status() == SpeechSynthesisStatus.READY && r.s3Key() != null && !r.s3Key().isBlank())
                .orElseThrow(() -> new ResourceNotFoundException("Generated audio is not available for current publication."));

        if (s3Client == null || !awsProperties.getS3().isEnabled()) {
            throw new ResourceNotFoundException("Audio storage is not enabled.");
        }
        try {
            return s3Client.getObjectAsBytes(GetObjectRequest.builder()
                            .bucket(awsProperties.getS3().getAudioBucket())
                            .key(record.s3Key())
                            .build())
                    .asByteArray();
        } catch (NoSuchKeyException ex) {
            throw new ResourceNotFoundException("Generated audio has expired or is no longer available.");
        } catch (S3Exception ex) {
            if (ex.statusCode() == 404) {
                throw new ResourceNotFoundException("Generated audio has expired or is no longer available.");
            }
            throw ex;
        }
    }

    private String resolveVerifiedText(
            String tenantId,
            String venueId,
            String announcementId,
            AnnouncementVersion version,
            String targetLang,
            String fingerprint) {
        String sourceLang = LanguageRegistry.findByCode(version.content().language())
                .map(l -> l.code())
                .orElse("en");
        if (sourceLang.equals(targetLang)) {
            return formatAnnouncementSpeechText(
                    version.content().title(),
                    version.content().message(),
                    version.content().location(),
                    version.content().requiredAction());
        }
        var translated = translationRepository
                .findByVersionAndLanguage(tenantId, venueId, announcementId, version.versionNumber(), targetLang)
                .filter(tr -> tr.status() == TranslationStatus.TRANSLATED)
                .filter(tr -> fingerprint.equals(tr.sourceFingerprint()))
                .orElseThrow(() -> new BusinessConflictException(
                        "Verified translation for " + targetLang + " must be generated before speech synthesis."));
        return formatAnnouncementSpeechText(
                translated.translatedTitle(),
                translated.translatedMessage(),
                translated.translatedLocation(),
                translated.translatedRequiredAction());
    }

    private static String formatAnnouncementSpeechText(
            String title,
            String message,
            String location,
            String requiredAction) {
        StringBuilder sb = new StringBuilder();
        if (title != null && !title.isBlank()) {
            sb.append(title.trim()).append(". ");
        }
        if (message != null && !message.isBlank()) {
            sb.append(message.trim());
        }
        if (location != null && !location.isBlank()) {
            sb.append(" Location: ").append(location.trim()).append(".");
        }
        if (requiredAction != null && !requiredAction.isBlank()) {
            sb.append(" ").append(requiredAction.trim()).append(".");
        }
        return sb.toString().trim();
    }

    private String buildS3Key(String tenantId, String venueId, String announcementId, int versionNumber, String lang) {
        String prefix = awsProperties != null ? awsProperties.getS3().getAudioPrefix() : "audio/";
        if (!prefix.endsWith("/")) {
            prefix = prefix + "/";
        }
        return prefix + "tts/" + tenantId + "/" + venueId + "/" + announcementId + "/v" + versionNumber + "/" + lang + ".mp3";
    }
}
