package com.nobitech.jansignal.audio.application;

import com.nobitech.jansignal.audio.domain.AudioFormat;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.access.AccessDeniedException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;
import software.amazon.awssdk.services.s3.model.S3Exception;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AudioUploadServiceTests {

    private static final byte[] WAV_BYTES = new byte[]{
            'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'A', 'V', 'E', 'f', 'm', 't', ' '
    };
    private static final byte[] MP3_BYTES = new byte[]{'I', 'D', '3', 0x03, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00};
    private static final byte[] FLAC_BYTES = new byte[]{'f', 'L', 'a', 'C', 0x00, 0x00, 0x00, 0x22, 0x10, 0x00, 0x10, 0x00};
    private static final byte[] M4A_BYTES = new byte[]{0x00, 0x00, 0x00, 0x18, 'f', 't', 'y', 'p', 'M', '4', 'A', ' '};

    private S3Client s3Client;
    private VenueAuthorizationService authService;
    private AudioUploadService uploadService;
    private ActorIdentity actor;

    @BeforeEach
    void setUp() {
        s3Client = mock(S3Client.class);
        authService = mock(VenueAuthorizationService.class);
        AwsServicesProperties props = new AwsServicesProperties();
        props.getS3().setEnabled(true);
        props.getS3().setAudioBucket("jansignal-dev-audio-714652266520");
        uploadService = new AudioUploadService(s3Client, props, authService);
        actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "op-1");
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
    }

    @Test
    void uploadsValidWavMp3FlacAndM4aWithServerControlledKeys() {
        AudioUploadRecord wav = uploadService.uploadAudio(
                actor, "ten-1", "ven-1", new MockMultipartFile("file", "clip.wav", "audio/wav", WAV_BYTES));
        AudioUploadRecord mp3 = uploadService.uploadAudio(
                actor, "ten-1", "ven-1", new MockMultipartFile("file", "clip.mp3", "audio/mpeg", MP3_BYTES));
        AudioUploadRecord flac = uploadService.uploadAudio(
                actor, "ten-1", "ven-1", new MockMultipartFile("file", "clip.flac", "audio/flac", FLAC_BYTES));
        AudioUploadRecord m4a = uploadService.uploadAudio(
                actor, "ten-1", "ven-1", new MockMultipartFile("file", "clip.m4a", "audio/mp4", M4A_BYTES));

        assertThat(wav.audioFormat()).isEqualTo(AudioFormat.WAV);
        assertThat(mp3.audioFormat()).isEqualTo(AudioFormat.MP3);
        assertThat(flac.audioFormat()).isEqualTo(AudioFormat.FLAC);
        assertThat(m4a.audioFormat()).isEqualTo(AudioFormat.M4A);
        assertThat(wav.objectKey()).startsWith("tenants/ten-1/venues/ven-1/audio/").endsWith(".wav");
        assertThat(wav.uploadId()).isNotEqualTo(mp3.uploadId());

        // Tenant isolation check on lookup
        assertThat(uploadService.findByUploadIdForTenant("ten-1", "ven-1", wav.uploadId())).isPresent();
        assertThat(uploadService.findByUploadIdForTenant("ten-2", "ven-1", wav.uploadId())).isEmpty();
        assertThat(uploadService.findByUploadIdForTenant("ten-1", "ven-2", wav.uploadId())).isEmpty();

        ArgumentCaptor<PutObjectRequest> captor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client, org.mockito.Mockito.times(4)).putObject(captor.capture(), any(RequestBody.class));
        assertThat(captor.getAllValues().get(0).bucket()).isEqualTo("jansignal-dev-audio-714652266520");
    }

    @Test
    void rejectsEmptyFile() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.wav", "audio/wav", new byte[0]);
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-1", empty))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void rejectsOversizedFile() {
        byte[] tooLarge = new byte[(int) AudioUploadValidator.MAX_UPLOAD_BYTES + 1];
        MockMultipartFile oversized = new MockMultipartFile("file", "big.wav", "audio/wav", tooLarge);
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-1", oversized))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("10 MB");
    }

    @Test
    void rejectsUnsupportedFormatMismatchedSignatureAndPathTraversal() {
        MockMultipartFile txt = new MockMultipartFile("file", "notes.txt", "text/plain", WAV_BYTES);
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-1", txt))
                .isInstanceOf(IllegalArgumentException.class);

        MockMultipartFile spoofed = new MockMultipartFile("file", "fake.wav", "audio/wav", new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-1", spoofed))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("signature");

        MockMultipartFile traversal = new MockMultipartFile("file", "../evil.wav", "audio/wav", WAV_BYTES);
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-1", traversal))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("path traversal");
    }

    @Test
    void rejectsUnauthorizedOperatorOrVenue() {
        doThrow(new AccessDeniedException("Denied"))
                .when(authService).authorizeVenueAccess(actor, "ten-1", "ven-denied");
        MockMultipartFile wav = new MockMultipartFile("file", "ok.wav", "audio/wav", WAV_BYTES);
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-denied", wav))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void handlesS3ServiceFailureSafely() {
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenThrow(S3Exception.builder().statusCode(500).message("Internal Error").build());
        MockMultipartFile wav = new MockMultipartFile("file", "ok.wav", "audio/wav", WAV_BYTES);
        assertThatThrownBy(() -> uploadService.uploadAudio(actor, "ten-1", "ven-1", wav))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Audio storage service failed");
    }
}
