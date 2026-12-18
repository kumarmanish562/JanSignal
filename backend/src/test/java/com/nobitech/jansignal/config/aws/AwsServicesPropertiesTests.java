package com.nobitech.jansignal.config.aws;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class AwsServicesPropertiesTests {

    @Test
    void disabledServicesDoNotRequireCloudResources() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.LOCAL);
        props.setRegion("");
        assertDoesNotThrow(props::validate);
        assertFalse(props.getS3().isEnabled());
        assertFalse(props.getTranscribe().isEnabled());
        assertFalse(props.getBedrock().isEnabled());
        assertFalse(props.getTranslate().isEnabled());
    }

    @Test
    void validDevelopmentConfigurationPassesValidation() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.DEVELOPMENT);
        props.setRegion("ap-south-1");
        props.setProfile("jansignal-dev");

        props.getS3().setEnabled(true);
        props.getS3().setAudioBucket("jansignal-dev-audio-714652266520");

        props.getTranscribe().setEnabled(true);
        props.getTranscribe().setJobNamePrefix("jansignal-dev-");
        props.getTranscribe().setDefaultLanguageCode("en-IN");

        props.getBedrock().setEnabled(true);
        props.getBedrock().setInferenceProfileId("apac.amazon.nova-lite-v1:0");
        props.getBedrock().setMaxTokens(1024);

        props.getTranslate().setEnabled(true);
        props.getTranslate().setDefaultSourceLanguage("en");
        props.getTranslate().setSupportedTargetLanguages(List.of("en", "hi"));

        assertDoesNotThrow(props::validate);
        assertEquals("jansignal-dev", props.getProfile());
    }

    @Test
    void productionDefaultsDoNotInheritDevProfileOrResources() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setEnvironment(AwsServicesProperties.EnvironmentMode.PRODUCTION);
        assertNull(props.getProfile());
        assertNull(props.getS3().getAudioBucket());
        assertNull(props.getTranscribe().getJobNamePrefix());
        assertNull(props.getBedrock().getInferenceProfileId());
    }

    @Test
    void rejectsInvalidRegionWhenServiceEnabled() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.setRegion("invalid-region-99");
        props.getS3().setEnabled(true);
        props.getS3().setAudioBucket("jansignal-dev-audio-714652266520");
        assertThrows(IllegalStateException.class, props::validate);
    }

    @Test
    void rejectsMissingS3BucketWhenEnabled() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.getS3().setEnabled(true);
        props.getS3().setAudioBucket(" ");
        assertThrows(IllegalStateException.class, props::validate);
    }

    @Test
    void rejectsMissingTranscribePrefixWhenEnabled() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.getTranscribe().setEnabled(true);
        props.getTranscribe().setJobNamePrefix("");
        assertThrows(IllegalStateException.class, props::validate);
    }

    @Test
    void rejectsMissingBedrockInferenceProfileWhenEnabled() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.getBedrock().setEnabled(true);
        props.getBedrock().setInferenceProfileId(null);
        assertThrows(IllegalStateException.class, props::validate);
    }

    @Test
    void rejectsInvalidTranslateLanguageWhenEnabled() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.getTranslate().setEnabled(true);
        props.getTranslate().setSupportedTargetLanguages(List.of("en", "invalid_lang!"));
        assertThrows(IllegalStateException.class, props::validate);
    }

    @Test
    void rejectsNonPositiveNetworkTimeoutAndInvalidRetries() {
        AwsServicesProperties props = new AwsServicesProperties();
        props.getNetwork().setConnectTimeout(Duration.ZERO);
        assertThrows(IllegalStateException.class, props::validate);

        AwsServicesProperties props2 = new AwsServicesProperties();
        props2.getNetwork().setMaxAttempts(6);
        assertThrows(IllegalStateException.class, props2::validate);
    }
}
