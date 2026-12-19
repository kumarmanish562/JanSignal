package com.nobitech.jansignal.translation.domain;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

public final class LanguageRegistry {

    public static final String PROVIDER_AMAZON = "AMAZON_TRANSLATE";

    private static final List<LanguageDefinition> ALL_LANGUAGES = List.of(
            new LanguageDefinition("en", "English", "English", "ltr", PROVIDER_AMAZON, "en", true),
            new LanguageDefinition("hi", "Hindi", "हिन्दी", "ltr", PROVIDER_AMAZON, "hi", true),
            new LanguageDefinition("bn", "Bengali", "বাংলা", "ltr", PROVIDER_AMAZON, "bn", false),
            new LanguageDefinition("gu", "Gujarati", "ગુજરાતી", "ltr", PROVIDER_AMAZON, "gu", false),
            new LanguageDefinition("kn", "Kannada", "ಕನ್ನಡ", "ltr", PROVIDER_AMAZON, "kn", false),
            new LanguageDefinition("ml", "Malayalam", "മലയാളം", "ltr", PROVIDER_AMAZON, "ml", false),
            new LanguageDefinition("mr", "Marathi", "मराठी", "ltr", PROVIDER_AMAZON, "mr", false),
            new LanguageDefinition("pa", "Punjabi", "ਪੰਜਾਬੀ", "ltr", PROVIDER_AMAZON, "pa", false),
            new LanguageDefinition("ta", "Tamil", "தமிழ்", "ltr", PROVIDER_AMAZON, "ta", false),
            new LanguageDefinition("te", "Telugu", "తెలుగు", "ltr", PROVIDER_AMAZON, "te", false),
            new LanguageDefinition("ur", "Urdu", "اردو", "rtl", PROVIDER_AMAZON, "ur", false)
    );

    private static final Map<String, LanguageDefinition> BY_CODE;

    static {
        Map<String, LanguageDefinition> map = new LinkedHashMap<>();
        for (LanguageDefinition lang : ALL_LANGUAGES) {
            map.put(lang.code(), lang);
        }
        BY_CODE = Map.copyOf(map);
    }

    private LanguageRegistry() {
    }

    public static List<LanguageDefinition> all() {
        return ALL_LANGUAGES;
    }

    public static Collection<String> codes() {
        return BY_CODE.keySet();
    }

    public static Optional<LanguageDefinition> findByCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalizeCode(code);
        return Optional.ofNullable(BY_CODE.get(normalized));
    }

    public static LanguageDefinition requireByCode(String code) {
        return findByCode(code)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported language code: " + code + ". Supported: " + String.join(", ", BY_CODE.keySet())));
    }

    public static String normalizeCode(String raw) {
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (BY_CODE.containsKey(trimmed)) {
            return trimmed;
        }
        int dash = trimmed.indexOf('-');
        if (dash > 0) {
            String base = trimmed.substring(0, dash);
            if (BY_CODE.containsKey(base)) {
                return base;
            }
        }
        return trimmed;
    }

    public static boolean isRtl(String code) {
        return findByCode(code).map(LanguageDefinition::isRtl).orElse(false);
    }
}
