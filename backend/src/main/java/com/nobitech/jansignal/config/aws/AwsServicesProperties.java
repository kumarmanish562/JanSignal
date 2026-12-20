package com.nobitech.jansignal.config.aws;

import jakarta.annotation.PostConstruct;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;
import software.amazon.awssdk.regions.Region;

import java.time.Duration;
import java.util.List;
import java.util.regex.Pattern;

@Validated
@ConfigurationProperties(prefix = "jansignal.aws")
public class AwsServicesProperties {

    private static final Pattern LANGUAGE_CODE_PATTERN = Pattern.compile("^[a-z]{2}(-[A-Za-z0-9]{2,8})?$");

    public enum EnvironmentMode {
        LOCAL,
        DEVELOPMENT,
        DEMO,
        PRODUCTION
    }

    @NotNull
    private EnvironmentMode environment = EnvironmentMode.LOCAL;

    private String region = "ap-south-1";

    private String profile;

    @Valid
    private final S3Properties s3 = new S3Properties();

    @Valid
    private final TranscribeProperties transcribe = new TranscribeProperties();

    @Valid
    private final BedrockProperties bedrock = new BedrockProperties();

    @Valid
    private final TranslateProperties translate = new TranslateProperties();

    @Valid
    private final PollyProperties polly = new PollyProperties();

    @Valid
    private final NetworkProperties network = new NetworkProperties();

    @PostConstruct
    public void validate() {
        network.validate();

        if ((environment == EnvironmentMode.PRODUCTION || environment == EnvironmentMode.DEMO)
                && profile != null && !profile.isBlank()) {
            throw new IllegalStateException(
                    "jansignal.aws.profile must not be configured in " + environment + " mode.");
        }

        boolean anyServiceEnabled = s3.isEnabled()
                || transcribe.isEnabled()
                || bedrock.isEnabled()
                || translate.isEnabled()
                || polly.isEnabled();

        if (!anyServiceEnabled) {
            return;
        }

        if (environment == EnvironmentMode.LOCAL) {
            throw new IllegalStateException(
                    "Real AWS AI/storage services must not be enabled in LOCAL environment mode.");
        }

        if (region == null || region.isBlank() || !isValidAwsRegion(region)) {
            throw new IllegalStateException(
                    "jansignal.aws.region must be a valid AWS region when AWS services are enabled, got: " + region);
        }

        if (s3.isEnabled()) {
            s3.validate();
            validateResourceIsolation(s3.getAudioBucket(), "jansignal.aws.s3.audio-bucket");
        }
        if (transcribe.isEnabled()) {
            transcribe.validate();
            validateResourceIsolation(transcribe.getJobNamePrefix(), "jansignal.aws.transcribe.job-name-prefix");
        }
        if (bedrock.isEnabled()) {
            bedrock.validate();
        }
        if (translate.isEnabled()) {
            translate.validate();
        }
        if (polly.isEnabled()) {
            polly.validate();
        }
    }

    private void validateResourceIsolation(String value, String propertyName) {
        if (value == null) {
            return;
        }
        String lower = value.toLowerCase();
        if (environment == EnvironmentMode.PRODUCTION
                && (lower.contains("jansignal-dev") || lower.contains("jansignal-local"))) {
            throw new IllegalStateException(
                    propertyName + " must not reference development or local resources in PRODUCTION mode: " + value);
        }
        if ((environment == EnvironmentMode.DEVELOPMENT || environment == EnvironmentMode.DEMO)
                && (lower.contains("jansignal-prod") || lower.contains("jansignal-local"))) {
            throw new IllegalStateException(
                    propertyName + " must not reference production or local resources in "
                            + environment + " mode: " + value);
        }
    }

    private static boolean isValidAwsRegion(String candidate) {
        return Region.regions().stream().anyMatch(r -> r.id().equals(candidate));
    }

    public EnvironmentMode getEnvironment() {
        return environment;
    }

    public void setEnvironment(EnvironmentMode environment) {
        this.environment = environment;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getProfile() {
        return profile;
    }

    public void setProfile(String profile) {
        this.profile = profile;
    }

    public S3Properties getS3() {
        return s3;
    }

    public TranscribeProperties getTranscribe() {
        return transcribe;
    }

    public BedrockProperties getBedrock() {
        return bedrock;
    }

    public TranslateProperties getTranslate() {
        return translate;
    }

    public PollyProperties getPolly() {
        return polly;
    }

    public NetworkProperties getNetwork() {
        return network;
    }

    public static class S3Properties {
        private boolean enabled = false;
        private String audioBucket;
        private String audioPrefix = "audio/";

        public void validate() {
            if (audioBucket == null || audioBucket.isBlank()) {
                throw new IllegalStateException(
                        "jansignal.aws.s3.audio-bucket must be configured when S3 is enabled.");
            }
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getAudioBucket() {
            return audioBucket;
        }

        public void setAudioBucket(String audioBucket) {
            this.audioBucket = audioBucket;
        }

        public String getAudioPrefix() {
            return audioPrefix;
        }

        public void setAudioPrefix(String audioPrefix) {
            this.audioPrefix = audioPrefix;
        }
    }

    public static class TranscribeProperties {
        private boolean enabled = false;
        private String jobNamePrefix;
        private String defaultLanguageCode = "en-IN";
        private boolean streamingEnabled = true;
        private boolean batchEnabled = true;

        public void validate() {
            if (jobNamePrefix == null || jobNamePrefix.isBlank()) {
                throw new IllegalStateException(
                        "jansignal.aws.transcribe.job-name-prefix must be configured when Transcribe is enabled.");
            }
            if (defaultLanguageCode == null || !LANGUAGE_CODE_PATTERN.matcher(defaultLanguageCode).matches()) {
                throw new IllegalStateException(
                        "jansignal.aws.transcribe.default-language-code must be a valid language code, got: "
                                + defaultLanguageCode);
            }
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getJobNamePrefix() {
            return jobNamePrefix;
        }

        public void setJobNamePrefix(String jobNamePrefix) {
            this.jobNamePrefix = jobNamePrefix;
        }

        public String getDefaultLanguageCode() {
            return defaultLanguageCode;
        }

        public void setDefaultLanguageCode(String defaultLanguageCode) {
            this.defaultLanguageCode = defaultLanguageCode;
        }

        public boolean isStreamingEnabled() {
            return streamingEnabled;
        }

        public void setStreamingEnabled(boolean streamingEnabled) {
            this.streamingEnabled = streamingEnabled;
        }

        public boolean isBatchEnabled() {
            return batchEnabled;
        }

        public void setBatchEnabled(boolean batchEnabled) {
            this.batchEnabled = batchEnabled;
        }
    }

    public static class BedrockProperties {
        private boolean enabled = false;
        private String inferenceProfileId;

        @Min(1)
        @Max(100000)
        private int maxTokens = 1024;

        @NotNull
        private Duration apiCallAttemptTimeout = Duration.ofSeconds(45);

        @NotNull
        private Duration apiCallTimeout = Duration.ofSeconds(120);

        public void validate() {
            if (inferenceProfileId == null || inferenceProfileId.isBlank()) {
                throw new IllegalStateException(
                        "jansignal.aws.bedrock.inference-profile-id must be configured when Bedrock is enabled.");
            }
            if (maxTokens < 1 || maxTokens > 100000) {
                throw new IllegalStateException(
                        "jansignal.aws.bedrock.max-tokens must be between 1 and 100000, got: " + maxTokens);
            }
            NetworkProperties.validatePositive(apiCallAttemptTimeout, "jansignal.aws.bedrock.api-call-attempt-timeout");
            NetworkProperties.validatePositive(apiCallTimeout, "jansignal.aws.bedrock.api-call-timeout");
            if (apiCallAttemptTimeout.compareTo(apiCallTimeout) > 0) {
                throw new IllegalStateException(
                        "jansignal.aws.bedrock.api-call-attempt-timeout must not exceed jansignal.aws.bedrock.api-call-timeout.");
            }
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getInferenceProfileId() {
            return inferenceProfileId;
        }

        public void setInferenceProfileId(String inferenceProfileId) {
            this.inferenceProfileId = inferenceProfileId;
        }

        public int getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(int maxTokens) {
            this.maxTokens = maxTokens;
        }

        public Duration getApiCallAttemptTimeout() {
            return apiCallAttemptTimeout;
        }

        public void setApiCallAttemptTimeout(Duration apiCallAttemptTimeout) {
            this.apiCallAttemptTimeout = apiCallAttemptTimeout;
        }

        public Duration getApiCallTimeout() {
            return apiCallTimeout;
        }

        public void setApiCallTimeout(Duration apiCallTimeout) {
            this.apiCallTimeout = apiCallTimeout;
        }
    }

    public static class TranslateProperties {
        private boolean enabled = false;
        private String defaultSourceLanguage = "en";
        private List<String> supportedTargetLanguages = List.of("en", "hi");

        public void validate() {
            if (defaultSourceLanguage == null || !LANGUAGE_CODE_PATTERN.matcher(defaultSourceLanguage).matches()) {
                throw new IllegalStateException(
                        "jansignal.aws.translate.default-source-language must be a valid language code, got: "
                                + defaultSourceLanguage);
            }
            if (supportedTargetLanguages == null || supportedTargetLanguages.isEmpty()) {
                throw new IllegalStateException(
                        "jansignal.aws.translate.supported-target-languages must not be empty when Translate is enabled.");
            }
            for (String lang : supportedTargetLanguages) {
                if (lang == null || !LANGUAGE_CODE_PATTERN.matcher(lang).matches()) {
                    throw new IllegalStateException(
                            "Unsupported or invalid target language code in jansignal.aws.translate.supported-target-languages: "
                                    + lang);
                }
            }
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getDefaultSourceLanguage() {
            return defaultSourceLanguage;
        }

        public void setDefaultSourceLanguage(String defaultSourceLanguage) {
            this.defaultSourceLanguage = defaultSourceLanguage;
        }

        public List<String> getSupportedTargetLanguages() {
            return supportedTargetLanguages;
        }

        public void setSupportedTargetLanguages(List<String> supportedTargetLanguages) {
            this.supportedTargetLanguages = supportedTargetLanguages;
        }
    }

    public static class NetworkProperties {
        @NotNull
        private Duration connectTimeout = Duration.ofSeconds(5);

        @NotNull
        private Duration connectionAcquisitionTimeout = Duration.ofSeconds(5);

        @NotNull
        private Duration socketTimeout = Duration.ofSeconds(30);

        @NotNull
        private Duration apiCallAttemptTimeout = Duration.ofSeconds(15);

        @NotNull
        private Duration apiCallTimeout = Duration.ofSeconds(45);

        @NotNull
        private Duration streamingTimeout = Duration.ofSeconds(60);

        @Min(1)
        @Max(5)
        private int maxAttempts = 3;

        @Min(1)
        @Max(500)
        private int maxConnections = 50;

        public void validate() {
            validatePositive(connectTimeout, "jansignal.aws.network.connect-timeout");
            validatePositive(connectionAcquisitionTimeout, "jansignal.aws.network.connection-acquisition-timeout");
            validatePositive(socketTimeout, "jansignal.aws.network.socket-timeout");
            validatePositive(apiCallAttemptTimeout, "jansignal.aws.network.api-call-attempt-timeout");
            validatePositive(apiCallTimeout, "jansignal.aws.network.api-call-timeout");
            validatePositive(streamingTimeout, "jansignal.aws.network.streaming-timeout");
            if (apiCallAttemptTimeout.compareTo(apiCallTimeout) > 0) {
                throw new IllegalStateException(
                        "jansignal.aws.network.api-call-attempt-timeout must not exceed jansignal.aws.network.api-call-timeout.");
            }
            if (maxAttempts < 1 || maxAttempts > 5) {
                throw new IllegalStateException(
                        "jansignal.aws.network.max-attempts must be between 1 and 5, got: " + maxAttempts);
            }
            if (maxConnections < 1 || maxConnections > 500) {
                throw new IllegalStateException(
                        "jansignal.aws.network.max-connections must be between 1 and 500, got: " + maxConnections);
            }
        }

        static void validatePositive(Duration duration, String propertyName) {
            if (duration == null || duration.isZero() || duration.isNegative()) {
                throw new IllegalStateException(propertyName + " must be a positive duration.");
            }
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getConnectionAcquisitionTimeout() {
            return connectionAcquisitionTimeout;
        }

        public void setConnectionAcquisitionTimeout(Duration connectionAcquisitionTimeout) {
            this.connectionAcquisitionTimeout = connectionAcquisitionTimeout;
        }

        public Duration getSocketTimeout() {
            return socketTimeout;
        }

        public void setSocketTimeout(Duration socketTimeout) {
            this.socketTimeout = socketTimeout;
        }

        public Duration getApiCallTimeout() {
            return apiCallTimeout;
        }

        public void setApiCallTimeout(Duration apiCallTimeout) {
            this.apiCallTimeout = apiCallTimeout;
        }

        public Duration getApiCallAttemptTimeout() {
            return apiCallAttemptTimeout;
        }

        public void setApiCallAttemptTimeout(Duration apiCallAttemptTimeout) {
            this.apiCallAttemptTimeout = apiCallAttemptTimeout;
        }

        public Duration getStreamingTimeout() {
            return streamingTimeout;
        }

        public void setStreamingTimeout(Duration streamingTimeout) {
            this.streamingTimeout = streamingTimeout;
        }

        public int getMaxAttempts() {
            return maxAttempts;
        }

        public void setMaxAttempts(int maxAttempts) {
            this.maxAttempts = maxAttempts;
        }

        public int getMaxConnections() {
            return maxConnections;
        }

        public void setMaxConnections(int maxConnections) {
            this.maxConnections = maxConnections;
        }
    }

    public static class PollyProperties {
        private boolean enabled = false;
        private String defaultEngine = "neural";
        @Min(100)
        @Max(3000)
        private int maxCharacters = 1500;

        public void validate() {
            if (!"neural".equalsIgnoreCase(defaultEngine) && !"standard".equalsIgnoreCase(defaultEngine)) {
                throw new IllegalStateException("jansignal.aws.polly.default-engine must be neural or standard.");
            }
        }

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getDefaultEngine() {
            return defaultEngine;
        }

        public void setDefaultEngine(String defaultEngine) {
            this.defaultEngine = defaultEngine;
        }

        public int getMaxCharacters() {
            return maxCharacters;
        }

        public void setMaxCharacters(int maxCharacters) {
            this.maxCharacters = maxCharacters;
        }
    }
}
