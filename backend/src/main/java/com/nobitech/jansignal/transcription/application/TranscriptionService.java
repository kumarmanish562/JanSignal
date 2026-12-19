package com.nobitech.jansignal.transcription.application;

import com.nobitech.jansignal.audio.application.AudioUploadService;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.common.exception.ResourceNotFoundException;
import com.nobitech.jansignal.common.persistence.DynamoDbKeyFactory;
import com.nobitech.jansignal.config.aws.AwsExceptionClassifier;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import com.nobitech.jansignal.transcription.domain.TranscriptionJobRecord;
import com.nobitech.jansignal.transcription.domain.TranscriptionStatus;
import com.nobitech.jansignal.transcription.persistence.TranscriptionJobRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.protocols.jsoncore.JsonNode;
import software.amazon.awssdk.protocols.jsoncore.JsonNodeParser;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.transcribe.TranscribeClient;
import software.amazon.awssdk.services.transcribe.model.ConflictException;
import software.amazon.awssdk.services.transcribe.model.GetTranscriptionJobRequest;
import software.amazon.awssdk.services.transcribe.model.LanguageCode;
import software.amazon.awssdk.services.transcribe.model.Media;
import software.amazon.awssdk.services.transcribe.model.StartTranscriptionJobRequest;
import software.amazon.awssdk.services.transcribe.model.TranscriptionJob;
import software.amazon.awssdk.services.transcribe.model.TranscriptionJobStatus;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Service
@ConditionalOnProperty(prefix = "jansignal.aws.transcribe", name = "enabled", havingValue = "true")
public class TranscriptionService {

    private static final Logger log = LoggerFactory.getLogger(TranscriptionService.class);
    private static final Set<String> SUPPORTED_LANGUAGES = Set.of("en-IN", "en-US", "hi-IN");
    private static final Duration MIN_REFRESH_INTERVAL = Duration.ofSeconds(3);
    private static final JsonNodeParser JSON_PARSER = JsonNodeParser.create();

    private final TranscribeClient transcribeClient;
    private final S3Client s3Client;
    private final AwsServicesProperties awsProperties;
    private final AudioUploadService audioUploadService;
    private final TranscriptionJobRepository jobRepository;
    private final VenueAuthorizationService authorizationService;

    public TranscriptionService(
            TranscribeClient transcribeClient,
            S3Client s3Client,
            AwsServicesProperties awsProperties,
            AudioUploadService audioUploadService,
            TranscriptionJobRepository jobRepository,
            VenueAuthorizationService authorizationService) {
        this.transcribeClient = transcribeClient;
        this.s3Client = s3Client;
        this.awsProperties = awsProperties;
        this.audioUploadService = audioUploadService;
        this.jobRepository = jobRepository;
        this.authorizationService = authorizationService;
    }

    public TranscriptionJobRecord startTranscription(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            String uploadId,
            String languageCode) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        if (languageCode == null || !SUPPORTED_LANGUAGES.contains(languageCode)) {
            throw new IllegalArgumentException(
                    "Unsupported languageCode. Supported values: en-IN, en-US, hi-IN.");
        }

        AudioUploadRecord upload = audioUploadService.findByUploadIdForTenant(tenantId, venueId, uploadId)
                .orElseThrow(() -> new ResourceNotFoundException("Audio upload not found."));

        String transcriptionId = deterministicTranscriptionId(tenantId, venueId, uploadId, languageCode);
        Optional<TranscriptionJobRecord> existing = jobRepository.findById(tenantId, venueId, transcriptionId);
        if (existing.isPresent()) {
            return existing.get();
        }

        String prefix = awsProperties.getTranscribe().getJobNamePrefix();
        String jobName = prefix + transcriptionId;
        String bucket = awsProperties.getS3().getAudioBucket();
        String outputKey = "tenants/" + tenantId + "/venues/" + venueId + "/transcriptions/" + transcriptionId + ".json";
        String mediaUri = "s3://" + bucket + "/" + upload.objectKey();
        Instant now = Instant.now();

        TranscriptionJobRecord pending = new TranscriptionJobRecord(
                transcriptionId, uploadId, tenantId, venueId, jobName, outputKey,
                languageCode, TranscriptionStatus.PENDING, null, now, now, null);
        jobRepository.save(pending);

        try {
            StartTranscriptionJobRequest request = StartTranscriptionJobRequest.builder()
                    .transcriptionJobName(jobName)
                    .languageCode(LanguageCode.fromValue(languageCode))
                    .mediaFormat(upload.audioFormat().getExtension())
                    .media(Media.builder().mediaFileUri(mediaUri).build())
                    .outputBucketName(bucket)
                    .outputKey(outputKey)
                    .build();
            transcribeClient.startTranscriptionJob(request);
        } catch (ConflictException alreadyExists) {
            log.info("Transcribe job already exists for deterministic jobName={}", jobName);
        } catch (SdkException ex) {
            var sanitized = AwsExceptionClassifier.sanitize("Transcribe", "StartTranscriptionJob", ex);
            log.warn("Transcribe StartTranscriptionJob failed: code={} classification={} requestId={}",
                    sanitized.errorCode(), sanitized.classification(), sanitized.requestId());
            TranscriptionJobRecord failed = new TranscriptionJobRecord(
                    transcriptionId, uploadId, tenantId, venueId, jobName, outputKey,
                    languageCode, TranscriptionStatus.FAILED, null, now, Instant.now(),
                    "Transcription submission failed (" + sanitized.errorCode() + ").");
            jobRepository.save(failed);
            return failed;
        }

        TranscriptionJobRecord submitted = new TranscriptionJobRecord(
                transcriptionId, uploadId, tenantId, venueId, jobName, outputKey,
                languageCode, TranscriptionStatus.SUBMITTED, null, now, Instant.now(), null);
        jobRepository.save(submitted);
        return submitted;
    }

    public TranscriptionJobRecord getAndRefresh(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            String transcriptionId) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        TranscriptionJobRecord current = jobRepository.findById(tenantId, venueId, transcriptionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transcription job not found."));

        if (current.status().isTerminal()) {
            return current;
        }

        Instant now = Instant.now();
        if (current.updatedAt() != null
                && Duration.between(current.updatedAt(), now).compareTo(MIN_REFRESH_INTERVAL) < 0) {
            return current;
        }

        TranscriptionJob awsJob;
        try {
            awsJob = transcribeClient.getTranscriptionJob(
                    GetTranscriptionJobRequest.builder().transcriptionJobName(current.jobName()).build())
                    .transcriptionJob();
        } catch (SdkException ex) {
            var sanitized = AwsExceptionClassifier.sanitize("Transcribe", "GetTranscriptionJob", ex);
            log.warn("Transcribe GetTranscriptionJob failed: code={} classification={} requestId={}",
                    sanitized.errorCode(), sanitized.classification(), sanitized.requestId());
            return current;
        }

        TranscriptionJobStatus awsStatus = awsJob.transcriptionJobStatus();
        if (awsStatus == TranscriptionJobStatus.IN_PROGRESS || awsStatus == TranscriptionJobStatus.QUEUED) {
            TranscriptionJobRecord updated = new TranscriptionJobRecord(
                    current.transcriptionId(), current.uploadId(), current.tenantId(), current.venueId(),
                    current.jobName(), current.outputObjectKey(), current.languageCode(),
                    TranscriptionStatus.IN_PROGRESS, null, current.createdAt(), now, null);
            jobRepository.save(updated);
            return updated;
        }

        if (awsStatus == TranscriptionJobStatus.FAILED) {
            TranscriptionJobRecord failed = new TranscriptionJobRecord(
                    current.transcriptionId(), current.uploadId(), current.tenantId(), current.venueId(),
                    current.jobName(), current.outputObjectKey(), current.languageCode(),
                    TranscriptionStatus.FAILED, null, current.createdAt(), now,
                    "Transcription job failed.");
            jobRepository.save(failed);
            return failed;
        }

        if (awsStatus == TranscriptionJobStatus.COMPLETED) {
            String transcript = fetchAndParseTranscript(current.outputObjectKey());
            TranscriptionJobRecord completed = new TranscriptionJobRecord(
                    current.transcriptionId(), current.uploadId(), current.tenantId(), current.venueId(),
                    current.jobName(), current.outputObjectKey(), current.languageCode(),
                    TranscriptionStatus.COMPLETED, transcript, current.createdAt(), now, null);
            jobRepository.save(completed);
            return completed;
        }

        return current;
    }

    public Optional<String> getCompletedTranscriptForTenant(String tenantId, String venueId, String transcriptionId) {
        return jobRepository.findById(tenantId, venueId, transcriptionId)
                .filter(r -> r.status() == TranscriptionStatus.COMPLETED && r.transcript() != null && !r.transcript().isBlank())
                .map(TranscriptionJobRecord::transcript);
    }

    private String fetchAndParseTranscript(String outputObjectKey) {
        String bucket = awsProperties.getS3().getAudioBucket();
        byte[] bytes = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                .bucket(bucket)
                .key(outputObjectKey)
                .build()).asByteArray();
        return parseTranscriptJson(new String(bytes, StandardCharsets.UTF_8));
    }

    public static String parseTranscriptJson(String json) {
        JsonNode root = JSON_PARSER.parse(json);
        JsonNode results = root.field("results").orElse(null);
        if (results == null) {
            throw new IllegalStateException("Transcript JSON missing 'results' field.");
        }
        List<JsonNode> transcripts = results.field("transcripts")
                .map(JsonNode::asArray)
                .orElse(List.of());
        if (transcripts.isEmpty()) {
            throw new IllegalStateException("Transcript JSON contains no transcripts.");
        }
        String text = transcripts.get(0).field("transcript")
                .map(JsonNode::asString)
                .orElse("")
                .trim();
        if (text.isEmpty()) {
            throw new IllegalStateException("Parsed transcript text is empty.");
        }
        return text;
    }

    public static String deterministicTranscriptionId(String tenantId, String venueId, String uploadId, String languageCode) {
        return "tr-" + DynamoDbKeyFactory.sha256Hex(tenantId + "|" + venueId + "|" + uploadId + "|" + languageCode).substring(0, 16);
    }
}
