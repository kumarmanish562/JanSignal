package com.nobitech.jansignal.audio.application;

import com.nobitech.jansignal.audio.domain.AudioFormat;
import com.nobitech.jansignal.audio.domain.AudioUploadRecord;
import com.nobitech.jansignal.audio.persistence.AudioUploadRepository;
import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.config.aws.AwsExceptionClassifier;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@ConditionalOnProperty(prefix = "jansignal.aws.s3", name = "enabled", havingValue = "true")
public class AudioUploadService {

    private static final Logger log = LoggerFactory.getLogger(AudioUploadService.class);

    private final S3Client s3Client;
    private final AwsServicesProperties awsProperties;
    private final VenueAuthorizationService authorizationService;
    private final AudioUploadRepository repository;
    private final Map<String, AudioUploadRecord> uploads = new ConcurrentHashMap<>();

    @Autowired
    public AudioUploadService(
            S3Client s3Client,
            AwsServicesProperties awsProperties,
            VenueAuthorizationService authorizationService,
            ObjectProvider<AudioUploadRepository> repositoryProvider) {
        this(s3Client, awsProperties, authorizationService, repositoryProvider.getIfAvailable());
    }

    public AudioUploadService(
            S3Client s3Client,
            AwsServicesProperties awsProperties,
            VenueAuthorizationService authorizationService) {
        this(s3Client, awsProperties, authorizationService, (AudioUploadRepository) null);
    }

    public AudioUploadService(
            S3Client s3Client,
            AwsServicesProperties awsProperties,
            VenueAuthorizationService authorizationService,
            AudioUploadRepository repository) {
        this.s3Client = s3Client;
        this.awsProperties = awsProperties;
        this.authorizationService = authorizationService;
        this.repository = repository;
    }

    public AudioUploadRecord uploadAudio(
            ActorIdentity actor,
            String tenantId,
            String venueId,
            MultipartFile file) {
        authorizationService.authorizeVenueAccess(actor, tenantId, venueId);
        AudioFormat format = AudioUploadValidator.validateAndResolveFormat(file);

        String uploadId = UUID.randomUUID().toString();
        String objectKey = buildObjectKey(tenantId, venueId, uploadId, format);
        String bucket = awsProperties.getS3().getAudioBucket();

        PutObjectRequest request = PutObjectRequest.builder()
                .bucket(bucket)
                .key(objectKey)
                .contentType(format.getCanonicalContentType())
                .build();

        try (InputStream stream = file.getInputStream()) {
            s3Client.putObject(request, RequestBody.fromInputStream(stream, file.getSize()));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to read uploaded audio stream.", ex);
        } catch (SdkException ex) {
            var sanitized = AwsExceptionClassifier.sanitize("S3", "PutObject", ex);
            log.warn("S3 audio upload failed: code={} classification={} requestId={}",
                    sanitized.errorCode(), sanitized.classification(), sanitized.requestId());
            throw new IllegalStateException("Audio storage service failed (" + sanitized.errorCode() + ").");
        }

        AudioUploadRecord record = new AudioUploadRecord(
                uploadId,
                tenantId,
                venueId,
                format,
                format.getCanonicalContentType(),
                file.getSize(),
                objectKey,
                "UPLOADED",
                Instant.now());
        if (repository != null) {
            repository.save(record);
        } else {
            uploads.put(uploadId, record);
        }
        return record;
    }

    public Optional<AudioUploadRecord> findByUploadIdForTenant(String tenantId, String venueId, String uploadId) {
        if (repository != null) {
            return repository.findById(tenantId, venueId, uploadId);
        }
        AudioUploadRecord record = uploads.get(uploadId);
        if (record == null || !record.tenantId().equals(tenantId) || !record.venueId().equals(venueId)) {
            return Optional.empty();
        }
        return Optional.of(record);
    }

    public static String buildObjectKey(String tenantId, String venueId, String uploadId, AudioFormat format) {
        return "tenants/" + tenantId + "/venues/" + venueId + "/audio/" + uploadId + "." + format.getExtension();
    }
}
