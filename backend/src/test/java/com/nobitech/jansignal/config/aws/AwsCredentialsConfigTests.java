package com.nobitech.jansignal.config.aws;

import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsCredentials;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.auth.credentials.InstanceProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.ProfileCredentialsProvider;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AwsCredentialsConfigTests {

    @Test
    void localEnvironmentUsesIsolatedStaticDummyCredentials() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.LOCAL);

        AwsCredentialsProvider provider = AwsCredentialsConfig.createProvider(props);
        assertInstanceOf(StaticCredentialsProvider.class, provider);
        AwsCredentials creds = provider.resolveCredentials();
        assertEquals("jansignallocalkey", creds.accessKeyId());
    }

    @Test
    void developmentEnvironmentSelectsExplicitProfileProvider() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        props.setProfile("jansignal-dev");

        AwsCredentialsProvider provider = AwsCredentialsConfig.createProvider(props);
        assertInstanceOf(ProfileCredentialsProvider.class, provider);
    }

    @Test
    void developmentEnvironmentRejectsMissingOrDisallowedProfiles() {
        AwsServicesProperties missing = new AwsServicesProperties();
        missing.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        missing.setProfile(" ");
        assertThrows(IllegalStateException.class, () -> AwsCredentialsConfig.createProvider(missing));

        AwsServicesProperties defaultProfile = new AwsServicesProperties();
        defaultProfile.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        defaultProfile.setProfile("default");
        assertThrows(IllegalStateException.class, () -> AwsCredentialsConfig.createProvider(defaultProfile));

        AwsServicesProperties personalProfile = new AwsServicesProperties();
        personalProfile.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        personalProfile.setProfile("personal");
        assertThrows(IllegalStateException.class, () -> AwsCredentialsConfig.createProvider(personalProfile));
    }

    @Test
    void productionEnvironmentUsesInstanceProfileCredentialsProvider() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.PRODUCTION);

        AwsCredentialsProvider provider = AwsCredentialsConfig.createProvider(props);
        assertInstanceOf(InstanceProfileCredentialsProvider.class, provider);
    }

    @Test
    void demoEnvironmentUsesInstanceProfileCredentialsProvider() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.DEMO);

        AwsCredentialsProvider provider = AwsCredentialsConfig.createProvider(props);
        assertInstanceOf(InstanceProfileCredentialsProvider.class, provider);
    }

    @Test
    void beanLifecycleCreatesProviderAndClosesSafely() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        props.setProfile("jansignal-dev");

        AwsCredentialsConfig config = new AwsCredentialsConfig();
        AwsCredentialsProvider provider = config.awsCredentialsProvider(props);
        assertNotNull(provider);
        assertDoesNotThrow(config::closeProvider);
    }
}
