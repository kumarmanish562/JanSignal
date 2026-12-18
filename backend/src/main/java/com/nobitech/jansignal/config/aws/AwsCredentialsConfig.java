package com.nobitech.jansignal.config.aws;

import jakarta.annotation.PreDestroy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.InstanceProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.utils.SdkAutoCloseable;

import java.util.Set;

@Configuration
public class AwsCredentialsConfig {

    private static final Set<String> DISALLOWED_DEV_PROFILES = Set.of("default", "personal");

    private AwsCredentialsProvider managedProvider;

    @Bean
    public AwsCredentialsProvider awsCredentialsProvider(AwsServicesProperties properties) {
        this.managedProvider = createProvider(properties);
        return this.managedProvider;
    }

    static AwsCredentialsProvider createProvider(AwsServicesProperties properties) {
        AwsServicesProperties.EnvironmentMode env = properties.getEnvironment();
        if (env == AwsServicesProperties.EnvironmentMode.LOCAL) {
            return StaticCredentialsProvider.create(
                    AwsBasicCredentials.create("jansignallocalkey", "jansignallocalsecret"));
        }
        if (env == AwsServicesProperties.EnvironmentMode.DEVELOPMENT) {
            String profile = properties.getProfile();
            if (profile == null || profile.isBlank()) {
                throw new IllegalStateException(
                        "jansignal.aws.profile must be explicitly configured in DEVELOPMENT mode.");
            }
            if (DISALLOWED_DEV_PROFILES.contains(profile.trim().toLowerCase())) {
                throw new IllegalStateException(
                        "jansignal.aws.profile must not use 'default' or 'personal' in DEVELOPMENT mode.");
            }
            return ProfileCredentialsProvider.builder()
                    .profileName(profile.trim())
                    .build();
        }
        // PRODUCTION: explicit EC2 runtime role credentials (no dev profile, no static keys)
        return InstanceProfileCredentialsProvider.builder().build();
    }

    @PreDestroy
    public void closeProvider() {
        if (managedProvider instanceof SdkAutoCloseable closeable) {
            closeable.close();
        }
    }
}
