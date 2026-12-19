package com.nobitech.jansignal.transcription.application;

import com.nobitech.jansignal.audio.application.AudioUploadService;
import com.nobitech.jansignal.audio.domain.AudioFormat;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.audio.persistence.AudioUploadRepository;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.config.aws.AwsCredentialsConfig;
import com.nobitech.jansignal.config.aws.AwsPropertiesConfig;
import com.nobitech.jansignal.config.aws.AwsServiceClientsConfig;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import com.nobitech.jansignal.config.dynamodb.DynamoDbConfig;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import com.nobitech.jansignal.transcription.domain.TranscriptionJobRecord;
import com.nobitech.jansignal.transcription.domain.TranscriptionStatus;
import com.nobitech.jansignal.transcription.persistence.TranscriptionJobRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.model.AttributeValue;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.transcribe.TranscribeClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@Tag("transcribe-cloud")
@EnabledIfSystemProperty(named = "jansignal.transcribe.it.enabled", matches = "true")
@SpringBootTest(classes = {
        AwsPropertiesConfig.class,
        AwsCredentialsConfig.class,
        AwsServiceClientsConfig.class,
        DynamoDbConfig.class,
        AudioUploadRepository.class,
        TranscriptionJobRepository.class
})
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.dynamodb.enabled=true",
        "jansignal.aws.s3.enabled=true",
        "jansignal.aws.transcribe.enabled=true",
        "jansignal.reconciliation.worker.enabled=false"
})
class TranscribeCloudIT {

    private static final Path AUDIO_FILE = Path.of(
            "C:\\Users\\qmani\\.gemini\\antigravity\\brain\\c9ec94a0-82af-4b0c-86ff-8c9a098fdd0a\\scratch\\train12855.wav");

    @Autowired private S3Client s3Client;
    @Autowired private TranscribeClient transcribeClient;
    @Autowired private DynamoDbClient dynamoDbClient;
    @Autowired private DynamoDbProperties dynamoDbProperties;
    @Autowired private AwsServicesProperties awsProperties;
    @Autowired private AudioUploadRepository audioUploadRepository;
    @Autowired private TranscriptionJobRepository transcriptionJobRepository;

    @Test
    void verifiesEndToEndTranscribeBatchWorkflow() throws Exception {
        String runId = UUID.randomUUID().toString().substring(0, 8);
        String tenantId = "tr-it-" + runId;
        String venueId = "ven-" + runId;
        String uploadId = UUID.randomUUID().toString();
        String objectKey = AudioUploadService.buildObjectKey(tenantId, venueId, uploadId, AudioFormat.WAV);
        String bucket = awsProperties.getS3().getAudioBucket();
        String table = dynamoDbProperties.getTableName();
        ActorIdentity actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "it-op");

        VenueAuthorizationService mockAuth = mock(VenueAuthorizationService.class);
        AudioUploadService uploadService = new AudioUploadService(s3Client, awsProperties, mockAuth, audioUploadRepository);
        TranscriptionService transcriptionService = new TranscriptionService(
                transcribeClient, s3Client, awsProperties, uploadService, transcriptionJobRepository, mockAuth);

        String transcriptionId = null;
        try {
            byte[] audioBytes = Files.readAllBytes(AUDIO_FILE);
            System.out.println("Uploading audio: bucket=" + bucket + ", key=" + objectKey + ", bytes=" + audioBytes.length);
            s3Client.putObject(PutObjectRequest.builder()
                    .bucket(bucket).key(objectKey).contentType("audio/wav").build(),
                    RequestBody.fromBytes(audioBytes));

            AudioUploadRecord upload = new AudioUploadRecord(
                    uploadId, tenantId, venueId, AudioFormat.WAV, "audio/wav",
                    audioBytes.length, objectKey, "UPLOADED", Instant.now());
            audioUploadRepository.save(upload);
            assertThat(uploadService.findByUploadIdForTenant(tenantId, venueId, uploadId)).isPresent();

            TranscriptionJobRecord submitted = transcriptionService.startTranscription(actor, tenantId, venueId, uploadId, "en-IN");
            transcriptionId = submitted.transcriptionId();
            System.out.println("Submitted Transcribe job: jobName=" + submitted.jobName() + ", outputKey=" + submitted.outputObjectKey());

            // Duplicate submission replay must return the same job without creating a second AWS job
            TranscriptionJobRecord replay = transcriptionService.startTranscription(actor, tenantId, venueId, uploadId, "en-IN");
            assertThat(replay.transcriptionId()).isEqualTo(transcriptionId);
            assertThat(replay.jobName()).isEqualTo(submitted.jobName());

            TranscriptionJobRecord current = submitted;
            long deadline = System.currentTimeMillis() + 180_000L;
            while (!current.status().isTerminal() && System.currentTimeMillis() < deadline) {
                Thread.sleep(5_000L);
                current = transcriptionService.getAndRefresh(actor, tenantId, venueId, transcriptionId);
                System.out.println("Transcribe status: " + current.status());
            }

            assertThat(current.status()).isEqualTo(TranscriptionStatus.COMPLETED);
            String transcript = transcriptionService.getCompletedTranscriptForTenant(tenantId, venueId, transcriptionId)
                    .orElseThrow();
            System.out.println("ACTUAL_TRANSCRIPT: " + transcript);
            String lower = transcript.toLowerCase();
            assertThat(lower).contains("platform");
            assertThat(lower.replace(",", "")).contains("12855");
        } finally {
            String pk = AudioUploadRepository.partitionKey(tenantId, venueId);
            dynamoDbClient.deleteItem(r -> r.tableName(table).key(Map.of(
                    "PK", AttributeValue.fromS(pk),
                    "SK", AttributeValue.fromS(AudioUploadRepository.sortKey(uploadId)))));
            if (transcriptionId != null) {
                String tId = transcriptionId;
                dynamoDbClient.deleteItem(r -> r.tableName(table).key(Map.of(
                        "PK", AttributeValue.fromS(pk),
                        "SK", AttributeValue.fromS(TranscriptionJobRepository.sortKey(tId)))));
            }
            System.out.println("Cleaned up DynamoDB keys for PK=" + pk);
        }
    }
}
