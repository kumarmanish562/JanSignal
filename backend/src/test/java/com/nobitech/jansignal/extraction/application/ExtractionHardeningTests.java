package com.nobitech.jansignal.extraction.application;

import com.nobitech.jansignal.extraction.domain.ExtractionResult;
import com.nobitech.jansignal.venue.domain.DomainType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ExtractionHardeningTests {

    @Test
    void recoversOmittedLocationAndNormalizesRoutineArrivalCategory() {
        String modelJson = """
                {
                  "domain": "RAILWAY",
                  "subjectType": "TRAIN",
                  "subjectIdentifier": "12,855",
                  "category": "PLATFORM_CHANGE",
                  "title": "Train 12855 Arrival",
                  "message": "Train 12855 will arrive at platform number 2.",
                  "location": null,
                  "scheduledTime": null,
                  "priority": "NORMAL",
                  "requiredAction": null,
                  "sourceLanguage": "en",
                  "missingFields": ["scheduledTime"],
                  "ambiguousFields": []
                }
                """;

        ExtractionResult result = ExtractionNormalizerAndValidator.parseAndValidate(
                modelJson,
                "Attention passengers. Train number 12855 will arrive at platform number 2.",
                "TRANSCRIPTION",
                "tr-1",
                "apac.amazon.nova-lite-v1:0",
                DomainType.RAILWAY);

        assertThat(result.eligibleForDraftCreation()).isTrue();
        assertThat(result.extracted().subjectIdentifier()).isEqualTo("12855");
        assertThat(result.extracted().location()).isEqualTo("Platform 2");
        assertThat(result.extracted().category()).isEqualTo("GENERAL");
        assertThat(result.validationWarnings())
                .anyMatch(w -> w.contains("recovered from source text"))
                .anyMatch(w -> w.contains("normalized to GENERAL"));
    }

    @Test
    void blocksDraftEligibilityWhenLocationMissingForPlatformChange() {
        String modelJson = """
                {
                  "domain": "RAILWAY",
                  "subjectType": "TRAIN",
                  "subjectIdentifier": "12855",
                  "category": "PLATFORM_CHANGE",
                  "title": "Train 12855 Changed",
                  "message": "Train 12855 platform has been changed.",
                  "location": null,
                  "scheduledTime": null,
                  "priority": "HIGH",
                  "requiredAction": null,
                  "sourceLanguage": "en",
                  "missingFields": ["location"],
                  "ambiguousFields": []
                }
                """;

        ExtractionResult result = ExtractionNormalizerAndValidator.parseAndValidate(
                modelJson,
                "Train 12855 platform has been changed.",
                "MANUAL_TEXT",
                null,
                "apac.amazon.nova-lite-v1:0",
                DomainType.RAILWAY);

        assertThat(result.eligibleForDraftCreation()).isFalse();
        assertThat(result.validationErrors())
                .anyMatch(e -> e.contains("location is required for category PLATFORM_CHANGE"));
    }
}
