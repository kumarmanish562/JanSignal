package com.nobitech.jansignal.speech.domain;

import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Verified Amazon Polly voice support in ap-south-1 for JanSignal's 11 translation languages.
 * Only Indian English (en) and Hindi (hi) have verified Polly voices; the remaining 9 languages
 * cleanly report unsupported voice rather than fabricating audio.
 */
public final class VoiceCapabilityRegistry {

    private static final Map<String, VoiceCapability> SUPPORTED_VOICES = Map.of(
            "en", new VoiceCapability("en", "en-IN", "Kajal", "neural"),
            "hi", new VoiceCapability("hi", "hi-IN", "Kajal", "neural"));

    private VoiceCapabilityRegistry() {
    }

    public static Optional<VoiceCapability> findForLanguage(String languageCode) {
        if (languageCode == null || languageCode.isBlank()) {
            return Optional.empty();
        }
        String normalized = languageCode.trim().toLowerCase(Locale.ROOT);
        int dash = normalized.indexOf('-');
        if (dash > 0) {
            normalized = normalized.substring(0, dash);
        }
        return Optional.ofNullable(SUPPORTED_VOICES.get(normalized));
    }

    public static boolean isSupported(String languageCode) {
        return findForLanguage(languageCode).isPresent();
    }
}
