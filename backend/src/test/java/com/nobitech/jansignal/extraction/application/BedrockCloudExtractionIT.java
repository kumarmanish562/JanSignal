package com.nobitech.jansignal.extraction.application;

import com.nobitech.jansignal.auth.application.VenueAuthorizationService;
import com.nobitech.jansignal.auth.domain.ActorIdentity;
import com.nobitech.jansignal.config.aws.AwsCredentialsConfig;
import com.nobitech.jansignal.config.aws.AwsPropertiesConfig;
import com.nobitech.jansignal.config.aws.AwsServiceClientsConfig;
import com.nobitech.jansignal.config.aws.AwsServicesProperties;
import com.nobitech.jansignal.extraction.domain.ExtractionResult;
import com.nobitech.jansignal.transcription.application.TranscriptionService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

@Tag("bedrock-cloud")
@EnabledIfSystemProperty(named = "jansignal.bedrock.it.enabled", matches = "true")
@SpringBootTest(classes = {AwsPropertiesConfig.class, AwsCredentialsConfig.class, AwsServiceClientsConfig.class})
@ActiveProfiles("development")
@TestPropertySource(properties = {
        "jansignal.aws.bedrock.enabled=true",
        "jansignal.dynamodb.enabled=false"
})
class BedrockCloudExtractionIT {

    private static final String ACTUAL_TRANSCRIPT =
            "Attention passengers. Train number 12,855 will arrive at platform number 2.";

    @Autowired private BedrockRuntimeClient bedrockClient;
    @Autowired private AwsServicesProperties awsProperties;

    @Test
    void extractsTrain12855AndPlatform2FromPhase15Transcript() {
        VenueAuthorizationService mockAuth = mock(VenueAuthorizationService.class);
        BedrockExtractionService service = new BedrockExtractionService(
                bedrockClient, awsProperties, mockAuth, (TranscriptionService) null);
        ActorIdentity actor = new ActorIdentity("https://cognito-idp.ap-south-1.amazonaws.com/pool", "it-op");

        ExtractionResult result = service.extractFromText(actor, "ten-it", "ven-it", "RAILWAY", ACTUAL_TRANSCRIPT);
        System.out.println("BEDROCK_EXTRACTED: " + result.extracted());
        assertThat(result.operatorReviewRequired()).isTrue();
        assertThat(result.eligibleForDraftCreation()).isTrue();
        assertThat(result.extracted().subjectIdentifier()).isEqualTo("12855");
        assertThat(result.extracted().location()).contains("2");
    }
}
