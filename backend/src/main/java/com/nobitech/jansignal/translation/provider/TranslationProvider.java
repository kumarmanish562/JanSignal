package com.nobitech.jansignal.translation.provider;

import com.nobitech.jansignal.translation.domain.LanguageDefinition;

public interface TranslationProvider {

    String providerId();

    boolean isAvailable();

    boolean supports(LanguageDefinition source, LanguageDefinition target);

    String translate(String text, LanguageDefinition source, LanguageDefinition target);
}
