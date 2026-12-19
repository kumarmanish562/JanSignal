package com.nobitech.jansignal.audio.application;

import com.nobitech.jansignal.audio.domain.AudioFormat;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.util.regex.Pattern;

public final class AudioUploadValidator {

    public static final long MAX_UPLOAD_BYTES = 10L * 1024L * 1024L;
    private static final int HEADER_BYTES = 12;
    private static final Pattern SAFE_FILENAME = Pattern.compile("^[A-Za-z0-9._ -]+$");

    private AudioUploadValidator() {
    }

    public static AudioFormat validateAndResolveFormat(MultipartFile file) {
        if (file == null || file.isEmpty() || file.getSize() <= 0) {
            throw new IllegalArgumentException("Audio file must not be empty.");
        }
        if (file.getSize() > MAX_UPLOAD_BYTES) {
            throw new IllegalArgumentException("Audio file exceeds maximum allowed size of 10 MB.");
        }

        String originalFilename = file.getOriginalFilename();
        if (originalFilename == null || originalFilename.isBlank()) {
            throw new IllegalArgumentException("Audio filename is required.");
        }
        if (originalFilename.contains("/") || originalFilename.contains("\\")
                || originalFilename.contains("..") || !SAFE_FILENAME.matcher(originalFilename).matches()) {
            throw new IllegalArgumentException("Audio filename contains invalid characters or path traversal.");
        }

        int dotIndex = originalFilename.lastIndexOf('.');
        if (dotIndex <= 0 || dotIndex == originalFilename.length() - 1) {
            throw new IllegalArgumentException("Audio filename must include a supported extension.");
        }
        String extension = originalFilename.substring(dotIndex + 1);
        AudioFormat format = AudioFormat.fromExtension(extension)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unsupported audio format. Allowed formats: WAV, MP3, FLAC, M4A."));

        if (!format.acceptsMimeType(file.getContentType())) {
            throw new IllegalArgumentException(
                    "Content-Type does not match declared audio format: " + format.name());
        }

        byte[] header = readHeader(file);
        if (!format.matchesSignature(header)) {
            throw new IllegalArgumentException(
                    "Audio file signature does not match declared format: " + format.name());
        }

        return format;
    }

    private static byte[] readHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            byte[] buf = new byte[HEADER_BYTES];
            int total = 0;
            while (total < HEADER_BYTES) {
                int read = in.read(buf, total, HEADER_BYTES - total);
                if (read < 0) {
                    break;
                }
                total += read;
            }
            if (total == HEADER_BYTES) {
                return buf;
            }
            byte[] trimmed = new byte[total];
            System.arraycopy(buf, 0, trimmed, 0, total);
            return trimmed;
        } catch (IOException ex) {
            throw new IllegalArgumentException("Unable to inspect uploaded audio file.");
        }
    }
}
