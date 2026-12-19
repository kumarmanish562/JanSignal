package com.nobitech.jansignal.translation.provider;

import com.nobitech.jansignal.translation.domain.LanguageDefinition;
import com.nobitech.jansignal.translation.domain.LanguageRegistry;
import software.amazon.awssdk.services.translate.TranslateClient;
import software.amazon.awssdk.services.translate.model.TranslateTextRequest;

public class AmazonTranslateProvider implements TranslationProvider {

    private final TranslateClient translateClient;

    public AmazonTranslateProvider(TranslateClient translateClient) {
        this.translateClient = translateClient;
    }

    @Override
    public String providerId() {
        return LanguageRegistry.PROVIDER_AMAZON;
    }

    @Override
    public boolean isAvailable() {
        return translateClient != null;
    }

    @Override
    public boolean supports(LanguageDefinition source, LanguageDefinition target) {
        return source != null && target != null
                && source.supportsAmazonTranslate()
                && target.supportsAmazonTranslate();
    }

    @Override
    public String translate(String text, LanguageDefinition source, LanguageDefinition target) {
        if (!supports(source, target)) {
            throw new IllegalArgumentException(
                    "Amazon Translate does not support pair " + source.code() + " -> " + target.code());
        }
        return translateClient.translateText(TranslateTextRequest.builder()
                        .text(text)
                        .sourceLanguageCode(source.awsCode())
                        .targetLanguageCode(target.awsCode())
                        .build())
                .translatedText();
    }
}
