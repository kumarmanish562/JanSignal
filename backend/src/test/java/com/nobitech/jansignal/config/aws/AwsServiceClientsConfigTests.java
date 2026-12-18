package com.nobitech.jansignal.config.aws;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.transcribe.TranscribeClient;
import software.amazon.awssdk.services.transcribestreaming.TranscribeStreamingAsyncClient;
import software.amazon.awssdk.services.translate.TranslateClient;

import static org.assertj.core.api.Assertions.assertThat;

class AwsServiceClientsConfigTests {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(
                    AwsPropertiesConfig.class,
                    AwsCredentialsConfig.class,
                    AwsServiceClientsConfig.class);

    @Test
    void localModeDoesNotRegisterRealAwsServiceClients() {
        contextRunner
                .withPropertyValues(
                        "jansignal.aws.environment=LOCAL",
                        "jansignal.aws.region=ap-south-1")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(S3Client.class);
                    assertThat(context).doesNotHaveBean(TranscribeClient.class);
                    assertThat(context).doesNotHaveBean(TranscribeStreamingAsyncClient.class);
                    assertThat(context).doesNotHaveBean(BedrockRuntimeClient.class);
                    assertThat(context).doesNotHaveBean(TranslateClient.class);
                });
    }

    @Test
    void localModeRejectsAccidentalServiceEnablement() {
        contextRunner
                .withPropertyValues(
                        "jansignal.aws.environment=LOCAL",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.aws.s3.enabled=true",
                        "jansignal.aws.s3.audio-bucket=jansignal-dev-audio-714652266520")
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void developmentModeRegistersAllEnabledClientsAndClosesCleanly() {
        contextRunner
                .withPropertyValues(
                        "jansignal.aws.environment=DEVELOPMENT",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.aws.profile=jansignal-dev",
                        "jansignal.aws.s3.enabled=true",
                        "jansignal.aws.s3.audio-bucket=jansignal-dev-audio-714652266520",
                        "jansignal.aws.transcribe.enabled=true",
                        "jansignal.aws.transcribe.job-name-prefix=jansignal-dev-",
                        "jansignal.aws.transcribe.streaming-enabled=true",
                        "jansignal.aws.bedrock.enabled=true",
                        "jansignal.aws.bedrock.inference-profile-id=apac.amazon.nova-lite-v1:0",
                        "jansignal.aws.translate.enabled=true")
                .run(context -> {
                    assertThat(context).hasSingleBean(S3Client.class);
                    assertThat(context).hasSingleBean(TranscribeClient.class);
                    assertThat(context).hasSingleBean(TranscribeStreamingAsyncClient.class);
                    assertThat(context).hasSingleBean(BedrockRuntimeClient.class);
                    assertThat(context).hasSingleBean(TranslateClient.class);
                });
    }

    @Test
    void productionModeRegistersEnabledClientsWithoutDevProfile() {
        contextRunner
                .withPropertyValues(
                        "jansignal.aws.environment=PRODUCTION",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.aws.bedrock.enabled=true",
                        "jansignal.aws.bedrock.inference-profile-id=apac.amazon.nova-lite-v1:0")
                .run(context -> {
                    assertThat(context).hasSingleBean(BedrockRuntimeClient.class);
                    assertThat(context).doesNotHaveBean(S3Client.class);
                });
    }
}
