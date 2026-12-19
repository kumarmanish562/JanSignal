package com.nobitech.jansignal.audio.domain;

import java.util.Locale;
import java.util.Optional;
import java.util.Set;

public enum AudioFormat {
    WAV("wav", "audio/wav", Set.of("audio/wav", "audio/x-wav", "audio/wave")),
    MP3("mp3", "audio/mpeg", Set.of("audio/mpeg", "audio/mp3")),
    FLAC("flac", "audio/flac", Set.of("audio/flac", "audio/x-flac")),
    M4A("m4a", "audio/mp4", Set.of("audio/mp4", "audio/x-m4a", "audio/m4a"));

    private final String extension;
    private final String canonicalContentType;
    private final Set<String> acceptedMimeTypes;

    AudioFormat(String extension, String canonicalContentType, Set<String> acceptedMimeTypes) {
        this.extension = extension;
        this.canonicalContentType = canonicalContentType;
        this.acceptedMimeTypes = acceptedMimeTypes;
    }

    public String getExtension() {
        return extension;
    }

    public String getCanonicalContentType() {
        return canonicalContentType;
    }

    public boolean acceptsMimeType(String mimeType) {
        if (mimeType == null || mimeType.isBlank()) {
            return false;
        }
        String normalized = mimeType.trim().toLowerCase(Locale.ROOT);
        int semi = normalized.indexOf(';');
        if (semi > 0) {
            normalized = normalized.substring(0, semi).trim();
        }
        return acceptedMimeTypes.contains(normalized);
    }

    public boolean matchesSignature(byte[] header) {
        if (header == null || header.length < 4) {
            return false;
        }
        return switch (this) {
            case WAV -> header.length >= 12
                    && header[0] == 'R' && header[1] == 'I' && header[2] == 'F' && header[3] == 'F'
                    && header[8] == 'W' && header[9] == 'A' && header[10] == 'V' && header[11] == 'E';
            case MP3 -> (header[0] == 'I' && header[1] == 'D' && header[2] == '3')
                    || ((header[0] & 0xFF) == 0xFF && (header[1] & 0xE0) == 0xE0);
            case FLAC -> header[0] == 'f' && header[1] == 'L' && header[2] == 'a' && header[3] == 'C';
            case M4A -> header.length >= 8
                    && header[4] == 'f' && header[5] == 't' && header[6] == 'y' && header[7] == 'p';
        };
    }

    public static Optional<AudioFormat> fromExtension(String ext) {
        if (ext == null || ext.isBlank()) {
            return Optional.empty();
        }
        String normalized = ext.trim().toLowerCase(Locale.ROOT);
        for (AudioFormat format : values()) {
            if (format.extension.equals(normalized)) {
                return Optional.of(format);
            }
        }
        return Optional.empty();
    }
}
