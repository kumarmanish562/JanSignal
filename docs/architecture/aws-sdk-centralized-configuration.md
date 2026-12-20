# Milestone 12.2 — AWS SDK Dependency Implementation and Centralized AWS Configuration

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Dependencies Added (`backend/pom.xml`)

Retained `software.amazon.awssdk:bom:2.30.38`, `dynamodb`, and `dynamodb-enhanced`. Added without independent versions:

- `software.amazon.awssdk:sso`
- `software.amazon.awssdk:ssooidc`
- `software.amazon.awssdk:s3`
- `software.amazon.awssdk:transcribe`
- `software.amazon.awssdk:transcribestreaming`
- `software.amazon.awssdk:bedrockruntime`
- `software.amazon.awssdk:translate`

All resolved modules are aligned at `2.30.38`.

---

## 2. Centralized Configuration Architecture

- `AwsServicesProperties` (`@Validated`, `@ConfigurationProperties(prefix = "jansignal.aws")`) with nested `S3Properties`, `TranscribeProperties`, `BedrockProperties`, `TranslateProperties`, and `NetworkProperties`.
- `AwsPropertiesConfig` (`@Configuration`, `@EnableConfigurationProperties(AwsServicesProperties.class)`).
- Existing `DynamoDbProperties` and `DynamoDbConfig` (`jansignal.dynamodb.*`) remain unchanged.

---

## 3. Property & Environment Variable Reference

| Property | Env Variable | Dev Default | Prod Default |
| :--- | :--- | :--- | :--- |
| `jansignal.aws.environment` | — | `DEVELOPMENT` | `PRODUCTION` |
| `jansignal.aws.region` | `AWS_REGION` | `ap-south-1` | `ap-south-1` |
| `jansignal.aws.profile` | `AWS_PROFILE` | `jansignal-dev` | *(none)* |
| `jansignal.aws.s3.enabled` | `JANSIGNAL_AWS_S3_ENABLED` | `false` | `false` |
| `jansignal.aws.s3.audio-bucket` | `JANSIGNAL_AWS_S3_AUDIO_BUCKET` | `jansignal-dev-audio-714652266520` | *(empty)* |
| `jansignal.aws.s3.audio-prefix` | `JANSIGNAL_AWS_S3_AUDIO_PREFIX` | `audio/` | `audio/` |
| `jansignal.aws.transcribe.enabled` | `JANSIGNAL_AWS_TRANSCRIBE_ENABLED` | `false` | `false` |
| `jansignal.aws.transcribe.job-name-prefix` | `JANSIGNAL_AWS_TRANSCRIBE_JOB_PREFIX` | `jansignal-dev-` | *(empty)* |
| `jansignal.aws.transcribe.default-language-code` | `JANSIGNAL_AWS_TRANSCRIBE_LANGUAGE` | `en-IN` | `en-IN` |
| `jansignal.aws.bedrock.enabled` | `JANSIGNAL_AWS_BEDROCK_ENABLED` | `false` | `false` |
| `jansignal.aws.bedrock.inference-profile-id` | `JANSIGNAL_AWS_BEDROCK_INFERENCE_PROFILE` | `apac.amazon.nova-lite-v1:0` | *(empty)* |
| `jansignal.aws.bedrock.max-tokens` | `JANSIGNAL_AWS_BEDROCK_MAX_TOKENS` | `1024` | `1024` |
| `jansignal.aws.translate.enabled` | `JANSIGNAL_AWS_TRANSLATE_ENABLED` | `false` | `false` |
| `jansignal.aws.translate.default-source-language` | `JANSIGNAL_AWS_TRANSLATE_SOURCE_LANG` | `en` | `en` |
| `jansignal.aws.translate.supported-target-languages` | `JANSIGNAL_AWS_TRANSLATE_TARGET_LANGUAGES` | `en,hi` | `en,hi` |

---

## 4. Build & Test Verification

- `.\mvnw.cmd dependency:tree "-Dincludes=software.amazon.awssdk:*"`: **BUILD SUCCESS** (all modules aligned at `2.30.38`).
- `.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local"`: **BUILD SUCCESS** (`Tests run: 134, Failures: 0, Errors: 0, Skipped: 0`).
