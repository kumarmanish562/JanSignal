package com.nobitech.jansignal.speech.provider;

import com.nobitech.jansignal.speech.domain.VoiceCapability;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.polly.PollyClient;
import software.amazon.awssdk.services.polly.model.Engine;
import software.amazon.awssdk.services.polly.model.LanguageCode;
import software.amazon.awssdk.services.polly.model.OutputFormat;
import software.amazon.awssdk.services.polly.model.SynthesizeSpeechRequest;
import software.amazon.awssdk.services.polly.model.SynthesizeSpeechResponse;
import software.amazon.awssdk.services.polly.model.TextType;
import software.amazon.awssdk.services.polly.model.VoiceId;

public class AmazonPollySpeechProvider implements SpeechSynthesisProvider {

    private final PollyClient pollyClient;

    public AmazonPollySpeechProvider(PollyClient pollyClient) {
        this.pollyClient = pollyClient;
    }

    @Override
    public boolean isAvailable() {
        return pollyClient != null;
    }

    @Override
    public byte[] synthesizeMp3(String plainText, VoiceCapability voice) {
        if (!isAvailable()) {
            throw new IllegalStateException("Amazon Polly client is disabled.");
        }
        SynthesizeSpeechRequest request = SynthesizeSpeechRequest.builder()
                .text(plainText)
                .textType(TextType.TEXT)
                .outputFormat(OutputFormat.MP3)
                .voiceId(VoiceId.fromValue(voice.voiceId()))
                .engine(Engine.fromValue(voice.engine()))
                .languageCode(LanguageCode.fromValue(voice.pollyLanguageCode()))
                .build();

        ResponseBytes<SynthesizeSpeechResponse> bytes = pollyClient.synthesizeSpeechAsBytes(request);
        return bytes.asByteArray();
    }
}
