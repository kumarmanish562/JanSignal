package com.nobitech.jansignal.speech.domain;

public record VoiceCapability(
        String languageCode,
        String pollyLanguageCode,
        String voiceId,
        String engine) {
}
