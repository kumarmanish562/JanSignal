package com.nobitech.jansignal.transcription.application;

import com.nobitech.jansignal.audio.application.AudioUploadService;
import com.nobitech.jansignal.audio.domain.AudioFormat;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import com.nobitech.jansignal.transcription.domain.TranscriptionJobRecord;
import com.nobitech.jansignal.transcription.domain.TranscriptionStatus;
import com.nobitech.jansignal.transcription.persistence.TranscriptionJobRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import software.amazon.awssdk.core.ResponseBytes;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.GetObjectResponse;
import software.amazon.awssdk.services.transcribe.TranscribeClient;
import software.amazon.awssdk.services.transcribe.model.GetTranscriptionJobRequest;
import software.amazon.awssdk.services.transcribe.model.GetTranscriptionJobResponse;
import software.amazon.awssdk.services.transcribe.model.StartTranscriptionJobRequest;
import software.amazon.awssdk.services.transcribe.model.StartTranscriptionJobResponse;
import software.amazon.awssdk.services.transcribe.model.TranscribeException;
import software.amazon.awssdk.services.transcribe.model.TranscriptionJob;
import software.amazon.awssdk.services.transcribe.model.TranscriptionJobStatus;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class TranscriptionServiceTests {

    private TranscribeClient transcribeClient;
    private S3Client s3Client;
    private AudioUploadService audioUploadService;
    private TranscriptionJobRepository jobRepository;
    private VenueAuthorizationService authService;
    private TranscriptionService service;
    private ActorIdentity actor;
    private AudioUploadRecord upload;

    @BeforeEach
    void setUp() {
        transcribeClient = mock(TranscribeClient.class);
        s3Client = mock(S3Client.class);
        audioUploadService = mock(AudioUploadService.class);
        jobRepository = mock(TranscriptionJobRepository.class);
        authService = mock(VenueAuthorizationService.class);

        AwsServicesProperties props = new AwsServicesProperties();
        props.getS3().setEnabled(true);
        props.getS3().setAudioBucket("jansignal-dev-audio-714652266520");
        props.getTranscribe().setEnabled(true);
        props.getTranscribe().setJobNamePrefix("jansignal-dev-");

        service = new TranscriptionService(
                transcribeClient, s3Client, props, audioUploadService, jobRepository, authService);
        actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "op-1");
        upload = new AudioUploadRecord(
                "up-1", "ten-1", "ven-1", AudioFormat.WAV, "audio/wav", 1024L,
                "tenants/ten-1/venues/ven-1/audio/up-1.wav", "UPLOADED", Instant.now());
    }

    @Test
    void submitsTranscriptionJobWithDeterministicName() {
        when(audioUploadService.findByUploadIdForTenant("ten-1", "ven-1", "up-1"))
                .thenReturn(Optional.of(upload));
        when(jobRepository.findById(any(), any(), any())).thenReturn(Optional.empty());
        when(transcribeClient.startTranscriptionJob(any(StartTranscriptionJobRequest.class)))
                .thenReturn(StartTranscriptionJobResponse.builder().build());

        TranscriptionJobRecord result = service.startTranscription(actor, "ten-1", "ven-1", "up-1", "en-IN");
        assertThat(result.status()).isEqualTo(TranscriptionStatus.SUBMITTED);
        assertThat(result.jobName()).startsWith("jansignal-dev-tr-");
        assertThat(result.outputObjectKey()).startsWith("tenants/ten-1/venues/ven-1/transcriptions/");
    }

    @Test
    void returnsExistingJobOnDuplicateSubmission() {
        when(audioUploadService.findByUploadIdForTenant("ten-1", "ven-1", "up-1"))
                .thenReturn(Optional.of(upload));
        String id = TranscriptionService.deterministicTranscriptionId("ten-1", "ven-1", "up-1", "en-IN");
        TranscriptionJobRecord existing = new TranscriptionJobRecord(
                id, "up-1", "ten-1", "ven-1", "jansignal-dev-" + id, "out.json",
                "en-IN", TranscriptionStatus.SUBMITTED, null, Instant.now(), Instant.now(), null);
        when(jobRepository.findById("ten-1", "ven-1", id)).thenReturn(Optional.of(existing));

        TranscriptionJobRecord result = service.startTranscription(actor, "ten-1", "ven-1", "up-1", "en-IN");
        assertThat(result.transcriptionId()).isEqualTo(id);
        verify(transcribeClient, never()).startTranscriptionJob(any(StartTranscriptionJobRequest.class));
    }

    @Test
    void rejectsUnsupportedLanguageInvalidUploadAndUnauthorizedVenue() {
        assertThatThrownBy(() -> service.startTranscription(actor, "ten-1", "ven-1", "up-1", "fr-FR"))
                .isInstanceOf(IllegalArgumentException.class);

        when(audioUploadService.findByUploadIdForTenant("ten-1", "ven-1", "missing"))
                .thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.startTranscription(actor, "ten-1", "ven-1", "missing", "hi-IN"))
                .isInstanceOf(ResourceNotFoundException.class);

        doThrow(new AccessDeniedException("Denied"))
                .when(authService).authorizeVenueAccess(actor, "ten-1", "ven-denied");
        assertThatThrownBy(() -> service.startTranscription(actor, "ten-1", "ven-denied", "up-1", "en-IN"))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void handlesTranscribeStartFailureSafely() {
        when(audioUploadService.findByUploadIdForTenant("ten-1", "ven-1", "up-1"))
                .thenReturn(Optional.of(upload));
        when(jobRepository.findById(any(), any(), any())).thenReturn(Optional.empty());
        when(transcribeClient.startTranscriptionJob(any(StartTranscriptionJobRequest.class)))
                .thenThrow(TranscribeException.builder().statusCode(500).message("AWS Error").build());

        TranscriptionJobRecord result = service.startTranscription(actor, "ten-1", "ven-1", "up-1", "en-IN");
        assertThat(result.status()).isEqualTo(TranscriptionStatus.FAILED);
        assertThat(result.failureReason()).contains("Transcription submission failed");
    }

    @Test
    void refreshesInProgressAndCompletedWithTranscriptParsing() {
        Instant old = Instant.now().minusSeconds(10);
        TranscriptionJobRecord submitted = new TranscriptionJobRecord(
                "tr-1", "up-1", "ten-1", "ven-1", "jansignal-dev-tr-1", "tenants/ten-1/venues/ven-1/transcriptions/tr-1.json",
                "en-IN", TranscriptionStatus.SUBMITTED, null, old, old, null);
        when(jobRepository.findById("ten-1", "ven-1", "tr-1")).thenReturn(Optional.of(submitted));

        when(transcribeClient.getTranscriptionJob(any(GetTranscriptionJobRequest.class)))
                .thenReturn(GetTranscriptionJobResponse.builder()
                        .transcriptionJob(TranscriptionJob.builder().transcriptionJobStatus(TranscriptionJobStatus.IN_PROGRESS).build())
                        .build());
        assertThat(service.getAndRefresh(actor, "ten-1", "ven-1", "tr-1").status()).isEqualTo(TranscriptionStatus.IN_PROGRESS);

        when(transcribeClient.getTranscriptionJob(any(GetTranscriptionJobRequest.class)))
                .thenReturn(GetTranscriptionJobResponse.builder()
                        .transcriptionJob(TranscriptionJob.builder().transcriptionJobStatus(TranscriptionJobStatus.COMPLETED).build())
                        .build());
        String json = "{\"results\":{\"transcripts\":[{\"transcript\":\"Train 12855 arrives at Platform 2.\"}]}}";
        when(s3Client.getObjectAsBytes(any(GetObjectRequest.class)))
                .thenReturn(ResponseBytes.fromByteArray(GetObjectResponse.builder().build(), json.getBytes(StandardCharsets.UTF_8)));

        TranscriptionJobRecord completed = service.getAndRefresh(actor, "ten-1", "ven-1", "tr-1");
        assertThat(completed.status()).isEqualTo(TranscriptionStatus.COMPLETED);
        assertThat(completed.transcript()).isEqualTo("Train 12855 arrives at Platform 2.");
    }

    @Test
    void doesNotCallAwsForTerminalJobs() {
        TranscriptionJobRecord completed = new TranscriptionJobRecord(
                "tr-done", "up-1", "ten-1", "ven-1", "jansignal-dev-tr-done", "out.json",
                "en-IN", TranscriptionStatus.COMPLETED, "Done", Instant.now(), Instant.now(), null);
        when(jobRepository.findById("ten-1", "ven-1", "tr-done")).thenReturn(Optional.of(completed));

        TranscriptionJobRecord result = service.getAndRefresh(actor, "ten-1", "ven-1", "tr-done");
        assertThat(result.status()).isEqualTo(TranscriptionStatus.COMPLETED);
        verify(transcribeClient, never()).getTranscriptionJob(any(GetTranscriptionJobRequest.class));
    }
}
