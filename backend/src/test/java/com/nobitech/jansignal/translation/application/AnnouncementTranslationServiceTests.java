package com.nobitech.jansignal.translation.application;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.translation.domain.AnnouncementTranslationRecord;
import com.nobitech.jansignal.translation.domain.TranslationStatus;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import software.amazon.awssdk.services.translate.TranslateClient;
import software.amazon.awssdk.services.translate.model.TranslateException;
import software.amazon.awssdk.services.translate.model.TranslateTextRequest;
import software.amazon.awssdk.services.translate.model.TranslateTextResponse;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AnnouncementTranslationServiceTests {

    private TranslateClient translateClient;
    private AnnouncementTranslationRepository translationRepository;
    private AnnouncementApplicationService announcementService;
    private VenueAuthorizationService authService;
    private AnnouncementTranslationService service;
    private ActorIdentity actor;

    @BeforeEach
    void setUp() {
        translateClient = mock(TranslateClient.class);
        translationRepository = mock(AnnouncementTranslationRepository.class);
        announcementService = mock(AnnouncementApplicationService.class);
        authService = mock(VenueAuthorizationService.class);
        service = new AnnouncementTranslationService(
                translateClient, translationRepository, announcementService, authService);
        actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "op-1");
    }

    private AnnouncementVersion version(int num, String location, String fingerprint) {
        return new AnnouncementVersion(
                "ann-1", num,
                new AnnouncementContent(
                        "Train 12855 Arrival",
                        "Train 12855 will arrive at " + location,
                        location,
                        null,
                        "Proceed to " + location,
                        AnnouncementPriority.NORMAL,
                        "en",
                        Map.of(),
                        null),
                VerificationStatus.VERIFIED,
                PublicationStatus.NOT_PUBLISHED,
                fingerprint,
                1L,
                null,
                null,
                Instant.now());
    }

    @Test
    void translatesEnglishToHindiBoundToExactVersion() {
        when(announcementService.getVersion(actor, "ten-1", "ven-1", "ann-1", 1))
                .thenReturn(version(1, "Platform 2", "fp-v1"));
        when(announcementService.getVersion(actor, "ten-1", "ven-1", "ann-1", 2))
                .thenReturn(version(2, "Platform 4", "fp-v2"));
        when(translationRepository.findByVersionAndLanguage(any(), any(), any(), org.mockito.ArgumentMatchers.anyInt(), any()))
                .thenReturn(Optional.empty());
        when(translateClient.translateText(any(TranslateTextRequest.class)))
                .thenAnswer(inv -> {
                    TranslateTextRequest req = inv.getArgument(0);
                    return TranslateTextResponse.builder().translatedText("HI:" + req.text()).build();
                });

        AnnouncementTranslationRecord v1 = service.translateVersion(actor, "ten-1", "ven-1", "ann-1", 1, "hi");
        AnnouncementTranslationRecord v2 = service.translateVersion(actor, "ten-1", "ven-1", "ann-1", 2, "hi");

        assertThat(v1.status()).isEqualTo(TranslationStatus.TRANSLATED);
        assertThat(v1.versionNumber()).isEqualTo(1);
        assertThat(v1.translatedLocation()).contains("Platform 2");
        assertThat(v2.versionNumber()).isEqualTo(2);
        assertThat(v2.translatedLocation()).contains("Platform 4");
    }

    @Test
    void reusesCachedTranslationWhenFingerprintMatches() {
        AnnouncementVersion v1 = version(1, "Platform 2", "fp-v1");
        when(announcementService.getVersion(actor, "ten-1", "ven-1", "ann-1", 1)).thenReturn(v1);
        AnnouncementTranslationRecord cached = new AnnouncementTranslationRecord(
                "ten-1", "ven-1", "ann-1", 1, "en", "hi", "fp-v1",
                "ट्रेन 12855 आगमन", "ट्रेन 12855 प्लेटफार्म 2 पर आएगी", "प्लेटफार्म 2 पर जाएं", "प्लेटफार्म 2",
                TranslationStatus.TRANSLATED, null, Instant.now(), Instant.now());
        when(translationRepository.findByVersionAndLanguage("ten-1", "ven-1", "ann-1", 1, "hi"))
                .thenReturn(Optional.of(cached));

        AnnouncementTranslationRecord result = service.translateVersion(actor, "ten-1", "ven-1", "ann-1", 1, "hi");
        assertThat(result.translatedLocation()).isEqualTo("प्लेटफार्म 2");
        verify(translateClient, never()).translateText(any(TranslateTextRequest.class));
    }

    @Test
    void returnsUnavailableWithoutFabricatingTextWhenTranslateFails() {
        when(announcementService.getVersion(actor, "ten-1", "ven-1", "ann-1", 1))
                .thenReturn(version(1, "Platform 2", "fp-v1"));
        when(translationRepository.findByVersionAndLanguage("ten-1", "ven-1", "ann-1", 1, "hi"))
                .thenReturn(Optional.empty());
        when(translateClient.translateText(any(TranslateTextRequest.class)))
                .thenThrow(TranslateException.builder().statusCode(503).message("Unavailable").build());

        AnnouncementTranslationRecord result = service.translateVersion(actor, "ten-1", "ven-1", "ann-1", 1, "hi");
        assertThat(result.status()).isEqualTo(TranslationStatus.UNAVAILABLE);
        assertThat(result.translatedMessage()).isNull();
        assertThat(result.failureReason()).contains("Translation temporarily unavailable");
    }

    @Test
    void rejectsUnsupportedLanguageAndUnauthorizedVenue() {
        assertThatThrownBy(() -> service.translateVersion(actor, "ten-1", "ven-1", "ann-1", 1, "fr"))
                .isInstanceOf(IllegalArgumentException.class);

        doThrow(new AccessDeniedException("Denied"))
                .when(authService).authorizeVenueAccess(actor, "ten-1", "ven-denied");
        assertThatThrownBy(() -> service.translateVersion(actor, "ten-1", "ven-denied", "ann-1", 1, "hi"))
                .isInstanceOf(AccessDeniedException.class);
    }
}
