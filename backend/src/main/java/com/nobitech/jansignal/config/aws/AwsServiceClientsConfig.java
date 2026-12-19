package com.nobitech.jansignal.config.aws;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.http.SdkHttpClient;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.http.async.SdkAsyncHttpClient;
import software.amazon.awssdk.http.nio.netty.NettyNioAsyncHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.retries.StandardRetryStrategy;
import software.amazon.awssdk.services.bedrockruntime.BedrockRuntimeClient;
import software.amazon.awssdk.services.polly.PollyClient;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.transcribe.TranscribeClient;
import software.amazon.awssdk.services.transcribestreaming.TranscribeStreamingAsyncClient;
import software.amazon.awssdk.services.translate.TranslateClient;

@Configuration
public class AwsServiceClientsConfig {

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "jansignal.aws.s3", name = "enabled", havingValue = "true")
    public S3Client s3Client(
            AwsServicesProperties properties,
            AwsCredentialsProvider credentialsProvider) {
        assertCloudEnvironment(properties, "S3Client");
        return S3Client.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentialsProvider)
                .httpClientBuilder(syncHttpClientBuilder(properties))
                .overrideConfiguration(syncOverrideConfig(properties))
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "jansignal.aws.transcribe", name = "enabled", havingValue = "true")
    public TranscribeClient transcribeClient(
            AwsServicesProperties properties,
            AwsCredentialsProvider credentialsProvider) {
        assertCloudEnvironment(properties, "TranscribeClient");
        return TranscribeClient.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentialsProvider)
                .httpClientBuilder(syncHttpClientBuilder(properties))
                .overrideConfiguration(syncOverrideConfig(properties))
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "jansignal.aws.transcribe", name = {"enabled", "streaming-enabled"}, havingValue = "true")
    public TranscribeStreamingAsyncClient transcribeStreamingAsyncClient(
            AwsServicesProperties properties,
            AwsCredentialsProvider credentialsProvider) {
        assertCloudEnvironment(properties, "TranscribeStreamingAsyncClient");
        ClientOverrideConfiguration streamingOverride = ClientOverrideConfiguration.builder()
                .apiCallTimeout(properties.getNetwork().getStreamingTimeout())
                .retryStrategy(StandardRetryStrategy.builder().maxAttempts(1).build())
                .build();
        return TranscribeStreamingAsyncClient.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentialsProvider)
                .httpClientBuilder(asyncHttpClientBuilder(properties))
                .overrideConfiguration(streamingOverride)
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "jansignal.aws.bedrock", name = "enabled", havingValue = "true")
    public BedrockRuntimeClient bedrockRuntimeClient(
            AwsServicesProperties properties,
            AwsCredentialsProvider credentialsProvider) {
        assertCloudEnvironment(properties, "BedrockRuntimeClient");
        ClientOverrideConfiguration bedrockOverride = ClientOverrideConfiguration.builder()
                .apiCallTimeout(properties.getBedrock().getApiCallTimeout())
                .apiCallAttemptTimeout(properties.getBedrock().getApiCallAttemptTimeout())
                .retryStrategy(standardRetryStrategy(properties))
                .build();
        return BedrockRuntimeClient.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentialsProvider)
                .httpClientBuilder(syncHttpClientBuilder(properties))
                .overrideConfiguration(bedrockOverride)
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "jansignal.aws.translate", name = "enabled", havingValue = "true")
    public TranslateClient translateClient(
            AwsServicesProperties properties,
            AwsCredentialsProvider credentialsProvider) {
        assertCloudEnvironment(properties, "TranslateClient");
        return TranslateClient.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentialsProvider)
                .httpClientBuilder(syncHttpClientBuilder(properties))
                .overrideConfiguration(syncOverrideConfig(properties))
                .build();
    }

    @Bean(destroyMethod = "close")
    @ConditionalOnProperty(prefix = "jansignal.aws.polly", name = "enabled", havingValue = "true")
    public PollyClient pollyClient(
            AwsServicesProperties properties,
            AwsCredentialsProvider credentialsProvider) {
        assertCloudEnvironment(properties, "PollyClient");
        return PollyClient.builder()
                .region(Region.of(properties.getRegion()))
                .credentialsProvider(credentialsProvider)
                .httpClientBuilder(syncHttpClientBuilder(properties))
                .overrideConfiguration(syncOverrideConfig(properties))
                .build();
    }

    private static ClientOverrideConfiguration syncOverrideConfig(AwsServicesProperties properties) {
        return ClientOverrideConfiguration.builder()
                .apiCallTimeout(properties.getNetwork().getApiCallTimeout())
                .apiCallAttemptTimeout(properties.getNetwork().getApiCallAttemptTimeout())
                .retryStrategy(standardRetryStrategy(properties))
                .build();
    }

    private static SdkHttpClient.Builder<?> syncHttpClientBuilder(AwsServicesProperties properties) {
        AwsServicesProperties.NetworkProperties net = properties.getNetwork();
        return ApacheHttpClient.builder()
                .connectionTimeout(net.getConnectTimeout())
                .connectionAcquisitionTimeout(net.getConnectionAcquisitionTimeout())
                .socketTimeout(net.getSocketTimeout())
                .maxConnections(net.getMaxConnections());
    }

    private static SdkAsyncHttpClient.Builder<?> asyncHttpClientBuilder(AwsServicesProperties properties) {
        AwsServicesProperties.NetworkProperties net = properties.getNetwork();
        return NettyNioAsyncHttpClient.builder()
                .connectionTimeout(net.getConnectTimeout())
                .connectionAcquisitionTimeout(net.getConnectionAcquisitionTimeout())
                .maxConcurrency(net.getMaxConnections());
    }

    private static StandardRetryStrategy standardRetryStrategy(AwsServicesProperties properties) {
        return StandardRetryStrategy.builder()
                .maxAttempts(properties.getNetwork().getMaxAttempts())
                .build();
    }

    private static void assertCloudEnvironment(AwsServicesProperties properties, String clientName) {
        if (properties.getEnvironment() == AwsServicesProperties.EnvironmentMode.LOCAL) {
            throw new IllegalStateException(
                    clientName + " cannot be instantiated in LOCAL environment mode.");
        }
    }
}
