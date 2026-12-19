package com.nobitech.jansignal.speech.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.application.PublicAnnouncementService;
import com.nobitech.jansignal.announcement.domain.AnnouncementCategory;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.SubjectReference;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.BusinessConflictException;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import com.nobitech.jansignal.publication.domain.CurrentPublication;
import com.nobitech.jansignal.speech.domain.AnnouncementSpeechRecord;
import com.nobitech.jansignal.speech.domain.SpeechSynthesisStatus;
import com.nobitech.jansignal.speech.domain.VoiceCapabilityRegistry;
import com.nobitech.jansignal.speech.persistence.AnnouncementSpeechRepository;
import com.nobitech.jansignal.speech.provider.SpeechSynthesisProvider;
import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SpeechSynthesisServiceTests {

    private SpeechSynthesisProvider speechProvider;
    private S3Client s3Client;
    private AwsServicesProperties awsProps;
    private AnnouncementSpeechRepository speechRepo;
    private AnnouncementTranslationRepository translationRepo;
    private AnnouncementApplicationService announcementService;
    private PublicAnnouncementService publicService;
    private VenueAuthorizationService authService;
    private SpeechSynthesisService service;
    private final ActorIdentity actor = new ActorIdentity("https://issuer", "op-1");

    @BeforeEach
    void setUp() {
        speechProvider = mock(SpeechSynthesisProvider.class);
        s3Client = mock(S3Client.class);
        awsProps = new AwsServicesProperties();
        awsProps.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        awsProps.getS3().setEnabled(true);
        awsProps.getS3().setAudioBucket("jansignal-dev-audio-714652266520");
        speechRepo = mock(AnnouncementSpeechRepository.class);
        translationRepo = mock(AnnouncementTranslationRepository.class);
        announcementService = mock(AnnouncementApplicationService.class);
        publicService = mock(PublicAnnouncementService.class);
        authService = mock(VenueAuthorizationService.class);

        service = new SpeechSynthesisService(
                speechProvider, s3Client, awsProps, speechRepo, translationRepo,
                announcementService, publicService, authService);
    }

    private AnnouncementVersion verifiedVersion(int num, String location, String fp) {
        return new AnnouncementVersion(
                "ann-1", num,
                new AnnouncementContent(
                        "Train 12855",
                        "Train 12855 at " + location,
                        location, null, null,
                        AnnouncementPriority.HIGH, "en", Map.of(), null),
                VerificationStatus.VERIFIED, PublicationStatus.PUBLISHED,
                fp, 1L, null, null, Instant.now());
    }

    @Test
    void voiceRegistrySupportsOnlyEnAndHiAndRejectsOthers() {
        assertThat(VoiceCapabilityRegistry.findForLanguage("en")).isPresent();
        assertThat(VoiceCapabilityRegistry.findForLanguage("hi")).isPresent();
        assertThat(VoiceCapabilityRegistry.findForLanguage("ta")).isEmpty();
        assertThat(VoiceCapabilityRegistry.findForLanguage("ur")).isEmpty();
    }

    @Test
    void rejectsUnverifiedAnnouncementForSynthesis() {
        AnnouncementVersion draft = new AnnouncementVersion(
                "ann-1", 1,
                new AnnouncementContent("T", "M", "P2", null, null, AnnouncementPriority.NORMAL, "en", Map.of(), null),
                VerificationStatus.DRAFT, PublicationStatus.NOT_PUBLISHED,
                "fp-1", 1L, null, null, Instant.now());
        when(announcementService.getVersion(actor, "t1", "v1", "ann-1", 1)).thenReturn(draft);

        assertThatThrownBy(() -> service.synthesizeVersionSpeech(actor, "t1", "v1", "ann-1", 1, "en"))
                .isInstanceOf(BusinessConflictException.class)
                .hasMessageContaining("VERIFIED");
    }

    @Test
    void returnsUnsupportedVoiceWithoutCallingPollyForTamil() {
        when(announcementService.getVersion(actor, "t1", "v1", "ann-1", 1))
                .thenReturn(verifiedVersion(1, "Platform 2", "fp-1"));

        AnnouncementSpeechRecord res = service.synthesizeVersionSpeech(actor, "t1", "v1", "ann-1", 1, "ta");

        assertThat(res.status()).isEqualTo(SpeechSynthesisStatus.UNSUPPORTED_VOICE);
        verify(speechProvider, never()).synthesizeMp3(any(), any());
    }

    @Test
    void returnsUnavailableWhenPollyDisabled() {
        when(announcementService.getVersion(actor, "t1", "v1", "ann-1", 1))
                .thenReturn(verifiedVersion(1, "Platform 2", "fp-1"));
        when(speechRepo.findByVersionAndLanguage("t1", "v1", "ann-1", 1, "en")).thenReturn(Optional.empty());
        when(speechProvider.isAvailable()).thenReturn(false);

        AnnouncementSpeechRecord res = service.synthesizeVersionSpeech(actor, "t1", "v1", "ann-1", 1, "en");

        assertThat(res.status()).isEqualTo(SpeechSynthesisStatus.UNAVAILABLE);
        assertThat(res.failureReason()).contains("disabled");
    }

    @Test
    void synthesizesVersionBoundHindiAudioAndExcludesObsoleteVersionFromPublicAudio() {
        when(announcementService.getVersion(actor, "t1", "v1", "ann-1", 2))
                .thenReturn(verifiedVersion(2, "Platform 4", "fp-v2"));
        when(speechRepo.findByVersionAndLanguage("t1", "v1", "ann-1", 2, "hi")).thenReturn(Optional.empty());
        when(translationRepo.findByVersionAndLanguage("t1", "v1", "ann-1", 2, "hi"))
                .thenReturn(Optional.of(new AnnouncementTranslationRecord(
                        "t1", "v1", "ann-1", 2, "en", "hi", "fp-v2",
                        "ट्रेन 12855", "प्लेटफॉर्म 4", null, "प्लेटफॉर्म 4",
                        TranslationStatus.TRANSLATED, null, Instant.now(), Instant.now())));
        when(speechProvider.isAvailable()).thenReturn(true);
        when(speechProvider.synthesizeMp3(any(), any())).thenReturn(new byte[]{1, 2, 3});

        AnnouncementSpeechRecord res = service.synthesizeVersionSpeech(actor, "t1", "v1", "ann-1", 2, "hi");

        assertThat(res.status()).isEqualTo(SpeechSynthesisStatus.READY);
        assertThat(res.s3Key()).contains("/v2/hi.mp3");
        verify(s3Client).putObject(any(PutObjectRequest.class), any(RequestBody.class));

        // When v2 is authoritative and v2 audio is missing, public retrieval must NOT fall back to v1 audio
        CurrentPublication v2Current = new CurrentPublication(
                "ann-1", "t1", "v1", 2, 2L, AnnouncementCategory.PLATFORM_CHANGE,
                verifiedVersion(2, "Platform 4", "fp-v2").content(),
                new SubjectReference("TRAIN", "12855", "DEMO-001", "TRAIN 12855"),
                "fp-v2", Instant.now());
        when(publicService.getCurrentPublicationByQr("demo-rail-hub", "ann-1")).thenReturn(v2Current);
        when(speechRepo.findByVersionAndLanguage("t1", "v1", "ann-1", 2, "hi")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.loadPublicAudioBytes("demo-rail-hub", "ann-1", "hi"))
                .isInstanceOf(ResourceNotFoundException.class);
    }
}
