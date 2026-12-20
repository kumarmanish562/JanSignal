package com.nobitech.jansignal.config.aws;

import com.nobitech.jansignal.config.dynamodb.DynamoDbConfig;
import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.InstanceProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.s3.S3Client;

import static org.assertj.core.api.Assertions.assertThat;

class AwsEnvironmentIsolationTests {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withUserConfiguration(
                    AwsPropertiesConfig.class,
                    AwsCredentialsConfig.class,
                    AwsServiceClientsConfig.class,
                    AwsEnvironmentIsolationValidator.class,
                    DynamoDbConfig.class);

    @Test
    void localModeIsolatesDynamoDbLocalAndDisablesCloudClients() {
        runner.withPropertyValues(
                        "spring.profiles.active=local",
                        "jansignal.aws.environment=LOCAL",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-local-core",
                        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx).hasSingleBean(DynamoDbClient.class);
                    assertThat(ctx.getBean(AwsCredentialsProvider.class)).isInstanceOf(StaticCredentialsProvider.class);
                    assertThat(ctx).doesNotHaveBean(S3Client.class);
                    assertThat(ctx).doesNotHaveBean(BedrockRuntimeClient.class);
                });
    }

    @Test
    void rejectsConflictingEnvironmentProfiles() {
        runner.withPropertyValues(
                        "spring.profiles.active=local,development",
                        "jansignal.aws.environment=LOCAL")
                .run(ctx -> assertThat(ctx).hasFailed());

        runner.withPropertyValues(
                        "spring.profiles.active=development,production",
                        "jansignal.aws.environment=DEVELOPMENT",
                        "jansignal.aws.profile=jansignal-dev")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void allowsUnrelatedProfilesAlongsideEnvironmentProfile() {
        runner.withPropertyValues(
                        "spring.profiles.active=local,observability",
                        "jansignal.aws.environment=LOCAL")
                .run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    void rejectsInvalidConnectionModeCombinations() {
        runner.withPropertyValues(
                        "jansignal.aws.environment=LOCAL",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=CLOUD",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-dev-core")
                .run(ctx -> assertThat(ctx).hasFailed());

        runner.withPropertyValues(
                        "jansignal.aws.environment=DEVELOPMENT",
                        "jansignal.aws.profile=jansignal-dev",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-local-core",
                        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void rejectsCloudEndpointOverrideInCloudMode() {
        runner.withPropertyValues(
                        "jansignal.aws.environment=DEVELOPMENT",
                        "jansignal.aws.profile=jansignal-dev",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=CLOUD",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-dev-core",
                        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void rejectsDevProfileAndDevResourcesInProduction() {
        runner.withPropertyValues(
                        "jansignal.aws.environment=PRODUCTION",
                        "jansignal.aws.profile=jansignal-dev")
                .run(ctx -> assertThat(ctx).hasFailed());

        runner.withPropertyValues(
                        "jansignal.aws.environment=PRODUCTION",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.aws.s3.enabled=true",
                        "jansignal.aws.s3.audio-bucket=jansignal-dev-audio-714652266520")
                .run(ctx -> assertThat(ctx).hasFailed());
    }

    @Test
    void developmentUsesProfileProviderAndProductionUsesInstanceProfileProvider() {
        runner.withPropertyValues(
                        "jansignal.aws.environment=DEVELOPMENT",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.aws.profile=jansignal-dev",
                        "jansignal.aws.s3.enabled=true",
                        "jansignal.aws.s3.audio-bucket=jansignal-dev-audio-714652266520")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getBean(AwsCredentialsProvider.class)).isInstanceOf(ProfileCredentialsProvider.class);
                    assertThat(ctx).hasSingleBean(S3Client.class);
                });

        runner.withPropertyValues(
                        "jansignal.aws.environment=PRODUCTION",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.aws.s3.enabled=true",
                        "jansignal.aws.s3.audio-bucket=jansignal-prod-audio-714652266520")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getBean(AwsCredentialsProvider.class))
                            .isInstanceOf(InstanceProfileCredentialsProvider.class);
                    assertThat(ctx).hasSingleBean(S3Client.class);
                });
    }

    @Test
    void demoEnvironmentBindsCleanlyUsesInstanceProfileAndIsolatesResources() {
        runner.withPropertyValues(
                        "spring.profiles.active=demo",
                        "jansignal.aws.environment=DEMO",
                        "jansignal.aws.region=ap-south-1",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=CLOUD",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-dev-core",
                        "jansignal.aws.s3.enabled=true",
                        "jansignal.aws.s3.audio-bucket=jansignal-dev-audio-714652266520",
                        "jansignal.aws.transcribe.enabled=true",
                        "jansignal.aws.transcribe.job-name-prefix=jansignal-dev-",
                        "jansignal.aws.bedrock.enabled=true",
                        "jansignal.aws.bedrock.inference-profile-id=apac.amazon.nova-lite-v1:0",
                        "jansignal.aws.translate.enabled=true",
                        "jansignal.aws.polly.enabled=false")
                .run(ctx -> {
                    assertThat(ctx).hasNotFailed();
                    assertThat(ctx.getBean(AwsServicesProperties.class).getEnvironment())
                            .isEqualTo(AwsServicesProperties.EnvironmentMode.DEMO);
                    assertThat(ctx.getBean(AwsCredentialsProvider.class))
                            .isInstanceOf(InstanceProfileCredentialsProvider.class);
                    assertThat(ctx).hasSingleBean(DynamoDbClient.class);
                    assertThat(ctx).hasSingleBean(S3Client.class);
                });

        runner.withPropertyValues(
                        "spring.profiles.active=demo,production",
                        "jansignal.aws.environment=DEMO")
                .run(ctx -> assertThat(ctx).hasFailed());

        runner.withPropertyValues(
                        "spring.profiles.active=demo",
                        "jansignal.aws.environment=DEMO",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=CLOUD",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-prod-core")
                .run(ctx -> assertThat(ctx).hasFailed());

        runner.withPropertyValues(
                        "spring.profiles.active=demo",
                        "jansignal.aws.environment=DEMO",
                        "jansignal.dynamodb.enabled=true",
                        "jansignal.dynamodb.mode=LOCAL",
                        "jansignal.dynamodb.region=ap-south-1",
                        "jansignal.dynamodb.table-name=jansignal-local-core",
                        "jansignal.dynamodb.endpoint=http://127.0.0.1:8000")
                .run(ctx -> assertThat(ctx).hasFailed());
    }
}
