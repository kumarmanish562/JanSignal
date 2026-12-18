package com.nobitech.jansignal.config.dynamodb;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.client.config.ClientOverrideConfiguration;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.dynamodb.DynamoDbClient;
import software.amazon.awssdk.services.dynamodb.DynamoDbClientBuilder;

import java.time.Duration;

@Configuration
@EnableConfigurationProperties(DynamoDbProperties.class)
@ConditionalOnProperty(prefix = "jansignal.dynamodb", name = "enabled", havingValue = "true")
public class DynamoDbConfig {

    @Bean(destroyMethod = "close")
    public DynamoDbClient dynamoDbClient(
            DynamoDbProperties properties,
            ObjectProvider<AwsCredentialsProvider> awsCredentialsProvider) {
        Duration apiTimeout = properties.getMode() == DynamoDbProperties.ConnectionMode.LOCAL
                ? Duration.ofSeconds(15)
                : Duration.ofSeconds(5);
        Duration attemptTimeout = properties.getMode() == DynamoDbProperties.ConnectionMode.LOCAL
                ? Duration.ofSeconds(5)
                : Duration.ofSeconds(2);
        ClientOverrideConfiguration overrideConfig = ClientOverrideConfiguration.builder()
                .apiCallTimeout(apiTimeout)
                .apiCallAttemptTimeout(attemptTimeout)
                .build();

        DynamoDbClientBuilder builder = DynamoDbClient.builder()
                .region(Region.of(properties.getRegion()))
                .overrideConfiguration(overrideConfig);

        if (properties.getMode() == DynamoDbProperties.ConnectionMode.LOCAL) {
            builder.endpointOverride(properties.getEndpoint())
                    .credentialsProvider(StaticCredentialsProvider.create(
                            AwsBasicCredentials.create("jansignallocalkey", "jansignallocalsecret")));
        } else {
            builder.credentialsProvider(awsCredentialsProvider.getIfAvailable(DefaultCredentialsProvider::create));
        }

        return builder.build();
    }

    @Bean
    public DynamoDbEnhancedClient dynamoDbEnhancedClient(DynamoDbClient dynamoDbClient) {
        return DynamoDbEnhancedClient.builder()
                .dynamoDbClient(dynamoDbClient)
                .build();
    }
}
