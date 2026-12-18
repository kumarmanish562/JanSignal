package com.nobitech.jansignal.config.aws;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sts.StsClient;
import software.amazon.awssdk.services.sts.model.GetCallerIdentityResponse;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@Tag("aws-sso")
class AwsStsAuthenticationIT {

    @Test
    void verifiesJavaSdkStsAuthenticationWithJansignalDevSsoProfile() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        props.setRegion("ap-south-1");
        props.setProfile("jansignal-dev");

        AwsCredentialsConfig config = new AwsCredentialsConfig();
        AwsCredentialsProvider provider = config.awsCredentialsProvider(props);

        try (StsClient sts = StsClient.builder()
                .region(Region.AP_SOUTH_1)
                .credentialsProvider(provider)
                .build()) {
            GetCallerIdentityResponse identity = sts.getCallerIdentity();
            assertNotNull(identity.arn());
            assertFalse(identity.arn().endsWith(":root"), "Identity must not be root");
            assertTrue(identity.arn().contains("AWSReservedSSO_JanSignalDeveloperAccess"),
                    "Expected JanSignalDeveloperAccess assumed role, got: " + identity.arn());
            System.out.println("Verified Java SDK STS Identity ARN: " + identity.arn());
        } catch (RuntimeException ex) {
            throw new IllegalStateException(
                    "SSO session may be missing or expired. Run: aws sso login --profile jansignal-dev", ex);
        } finally {
            config.closeProvider();
        }
    }
}
