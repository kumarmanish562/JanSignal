package com.nobitech.jansignal.translation.domain;

public record LanguageDefinition(
        String code,
        String englishName,
        String nativeName,
        String direction,
        String provider,
        String awsCode,
        boolean transcribeSupported) {

    public boolean isRtl() {
        return "rtl".equalsIgnoreCase(direction);
    }

    public boolean supportsAmazonTranslate() {
        return awsCode != null && !awsCode.isBlank();
    }
}
