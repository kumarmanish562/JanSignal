package com.nobitech.jansignal.audio.application;

import com.nobitech.jansignal.config.aws.AwsCredentialsConfig;
import com.nobitech.jansignal.config.aws.AwsPropertiesConfig;
import com.nobitech.jansignal.config.aws.AwsServiceClientsConfig;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.GetObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("s3-cloud")
@EnabledIfSystemProperty(named = "jansignal.s3.it.enabled", matches = "true")
@SpringBootTest(classes = {AwsPropertiesConfig.class, AwsCredentialsConfig.class, AwsServiceClientsConfig.class})
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.aws.s3.enabled=true",
        "jansignal.dynamodb.enabled=false"
})
class S3CloudUploadIT {

    @Autowired private S3Client s3Client;
    @Autowired private AwsServicesProperties properties;

    @Test
    void verifiesPrivateS3UploadAndRead() {
        String bucket = properties.getS3().getAudioBucket();
        String key = "tenants/cloud-it/venues/ven-it/audio/" + UUID.randomUUID() + ".wav";
        byte[] wavHeader = new byte[]{'R', 'I', 'F', 'F', 0x24, 0x00, 0x00, 0x00, 'W', 'A', 'V', 'E'};

        s3Client.putObject(PutObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .contentType("audio/wav")
                .build(), RequestBody.fromBytes(wavHeader));

        byte[] readBack = s3Client.getObjectAsBytes(GetObjectRequest.builder()
                .bucket(bucket)
                .key(key)
                .build()).asByteArray();
        assertThat(readBack).isEqualTo(wavHeader);
    }
}
