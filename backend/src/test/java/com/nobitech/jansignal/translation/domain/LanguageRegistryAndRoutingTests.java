package com.nobitech.jansignal.translation.domain;

import com.nobitech.jansignal.announcement.application.AnnouncementApplicationService;
import com.nobitech.jansignal.announcement.domain.AnnouncementContent;
import com.nobitech.jansignal.announcement.domain.AnnouncementPriority;
import com.nobitech.jansignal.announcement.domain.AnnouncementVersion;
import com.nobitech.jansignal.announcement.domain.PublicationStatus;
import com.nobitech.jansignal.announcement.domain.VerificationStatus;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.translation.application.AnnouncementTranslationService;
import com.nobitech.jansignal.translation.persistence.AnnouncementTranslationRepository;
import com.nobitech.jansignal.translation.provider.AmazonTranslateProvider;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.services.translate.TranslateClient;
import software.amazon.awssdk.services.translate.model.TranslateTextRequest;
import software.amazon.awssdk.services.translate.model.TranslateTextResponse;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class LanguageRegistryAndRoutingTests {

    @Test
    void registryContainsOnly11AmazonTranslateLanguagesWithCorrectDirection() {
        List<LanguageDefinition> all = LanguageRegistry.all();
        assertThat(all).hasSize(11);

        Set<String> expectedCodes = Set.of("en", "hi", "bn", "gu", "kn", "ml", "mr", "pa", "ta", "te", "ur");
        assertThat(all.stream().map(LanguageDefinition::code).toList())
                .containsExactlyInAnyOrderElementsOf(expectedCodes);
        assertThat(all).allSatisfy(lang -> {
            assertThat(lang.provider()).isEqualTo(LanguageRegistry.PROVIDER_AMAZON);
            assertThat(lang.awsCode()).isEqualTo(lang.code());
        });

        assertThat(LanguageRegistry.requireByCode("ur").isRtl()).isTrue();
        assertThat(LanguageRegistry.requireByCode("hi").isRtl()).isFalse();
        assertThat(LanguageRegistry.requireByCode("ta").isRtl()).isFalse();

        // Transcription support remains strictly separated (en, hi only)
        assertThat(all.stream().filter(LanguageDefinition::transcribeSupported).map(LanguageDefinition::code).toList())
                .containsExactlyInAnyOrder("en", "hi");
    }

    @Test
    void rejectsUnsupportedLanguageCodesIncludingNonAwsLanguages() {
        assertThatThrownBy(() -> LanguageRegistry.requireByCode("or"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported language code");
        assertThatThrownBy(() -> LanguageRegistry.requireByCode("as"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported language code");
        assertThatThrownBy(() -> LanguageRegistry.requireByCode("xx-invalid"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Unsupported language code");
    }

    @Test
    void routesAmazonTranslateLanguageAndPreservesOperationalIdentifiers() {
        TranslateClient awsClient = mock(TranslateClient.class);
        AnnouncementTranslationRepository repo = mock(AnnouncementTranslationRepository.class);
        AnnouncementApplicationService annService = mock(AnnouncementApplicationService.class);
        VenueAuthorizationService authService = mock(VenueAuthorizationService.class);
        ActorIdentity actor = new ActorIdentity("https://issuer", "sub-1");

        AnnouncementVersion version = new AnnouncementVersion(
                "ann-1", 2,
                new AnnouncementContent(
                        "Train 12855",
                        "Train 12855 at Platform 4",
                        "Platform 4",
                        null,
                        null,
                        AnnouncementPriority.HIGH,
                        "en",
                        Map.of(),
                        null),
                VerificationStatus.VERIFIED,
                PublicationStatus.NOT_PUBLISHED,
                "fp-v2",
                1L,
                null,
                null,
                Instant.now());

        when(annService.getVersion(actor, "t1", "v1", "ann-1", 2)).thenReturn(version);
        when(repo.findByVersionAndLanguage("t1", "v1", "ann-1", 2, "ta")).thenReturn(Optional.empty());
        when(awsClient.translateText(any(TranslateTextRequest.class)))
                .thenAnswer(inv -> {
                    TranslateTextRequest req = inv.getArgument(0);
                    return TranslateTextResponse.builder().translatedText("TA:" + req.text()).build();
                });

        AnnouncementTranslationService service = new AnnouncementTranslationService(
                new AmazonTranslateProvider(awsClient), repo, annService, authService);

        AnnouncementTranslationRecord result = service.translateVersion(actor, "t1", "v1", "ann-1", 2, "ta");

        assertThat(result.status()).isEqualTo(TranslationStatus.TRANSLATED);
        assertThat(result.targetLanguage()).isEqualTo("ta");
        assertThat(result.translatedMessage()).contains("12855").contains("Platform 4");
        assertThat(result.versionNumber()).isEqualTo(2);
    }
}
