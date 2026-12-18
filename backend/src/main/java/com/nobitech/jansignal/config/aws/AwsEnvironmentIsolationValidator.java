package com.nobitech.jansignal.config.aws;

import com.nobitech.jansignal.config.dynamodb.DynamoDbProperties;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

@Configuration
public class AwsEnvironmentIsolationValidator {

    private static final Set<String> ENV_PROFILES = Set.of("local", "development", "production");

    private final Environment springEnvironment;
    private final AwsServicesProperties awsProperties;
    private final ObjectProvider<DynamoDbProperties> dynamoDbPropertiesProvider;

    public AwsEnvironmentIsolationValidator(
            Environment springEnvironment,
            AwsServicesProperties awsProperties,
            ObjectProvider<DynamoDbProperties> dynamoDbPropertiesProvider) {
        this.springEnvironment = springEnvironment;
        this.awsProperties = awsProperties;
        this.dynamoDbPropertiesProvider = dynamoDbPropertiesProvider;
    }

    @PostConstruct
    public void validateIsolation() {
        List<String> activeEnvProfiles = Arrays.stream(springEnvironment.getActiveProfiles())
                .map(String::toLowerCase)
                .filter(ENV_PROFILES::contains)
                .distinct()
                .toList();

        if (activeEnvProfiles.size() > 1) {
            throw new IllegalStateException(
                    "Conflicting Spring environment profiles active: " + activeEnvProfiles);
        }

        DynamoDbProperties dynamo = dynamoDbPropertiesProvider.getIfAvailable();
        if (dynamo == null || !dynamo.isEnabled()) {
            return;
        }

        AwsServicesProperties.EnvironmentMode awsEnv = awsProperties.getEnvironment();
        DynamoDbProperties.ConnectionMode dbMode = dynamo.getMode();

        if (awsEnv == AwsServicesProperties.EnvironmentMode.LOCAL
                && dbMode == DynamoDbProperties.ConnectionMode.CLOUD) {
            throw new IllegalStateException(
                    "DynamoDB CLOUD mode is not permitted when jansignal.aws.environment is LOCAL.");
        }
        if (awsEnv != AwsServicesProperties.EnvironmentMode.LOCAL
                && dbMode == DynamoDbProperties.ConnectionMode.LOCAL) {
            throw new IllegalStateException(
                    "DynamoDB LOCAL mode is not permitted when jansignal.aws.environment is " + awsEnv + ".");
        }
    }
}
