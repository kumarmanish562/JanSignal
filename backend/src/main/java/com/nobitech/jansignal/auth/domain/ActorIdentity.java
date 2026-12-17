package com.nobitech.jansignal.auth.domain;

public record ActorIdentity(String issuer, String subject) {
    public ActorIdentity {
        issuer = validate(issuer, "issuer");
        subject = validate(subject, "subject");
    }

    private static String validate(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be null or blank");
        }
        String trimmed = value.trim();
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (Character.isISOControl(c) || c == '#') {
                throw new IllegalArgumentException(field + " contains disallowed characters");
            }
        }
        return trimmed;
    }
}
