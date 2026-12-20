# Milestone 12.4 — Centralized AWS Service Client Configuration and Lifecycle Management

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Registered AWS Service Client Beans

`AwsServiceClientsConfig` (`com.nobitech.jansignal.config.aws`) registers singleton, thread-safe AWS SDK v2 clients with `@Bean(destroyMethod = "close")`:

| Bean | Condition | Override Config |
| :--- | :--- | :--- |
| `S3Client` | `jansignal.aws.s3.enabled=true` | `apiCallTimeout`, `apiCallAttemptTimeout` |
| `TranscribeClient` | `jansignal.aws.transcribe.enabled=true` | `apiCallTimeout`, `apiCallAttemptTimeout` |
| `TranscribeStreamingAsyncClient` | `jansignal.aws.transcribe.enabled=true` & `streaming-enabled=true` | `streamingTimeout` |
| `BedrockRuntimeClient` | `jansignal.aws.bedrock.enabled=true` | `apiCallTimeout`, `apiCallAttemptTimeout` |
| `TranslateClient` | `jansignal.aws.translate.enabled=true` | `apiCallTimeout`, `apiCallAttemptTimeout` |

All clients use `Region.of(properties.getRegion())` and the shared `AwsCredentialsProvider` bean. `assertCloudEnvironment` blocks instantiation in `LOCAL` mode.

---

## 2. HTTP Client & Lifecycle Management

- **Synchronous clients:** Use AWS SDK's default `ApacheHttpClient` (`2.30.38`, on `runtime` classpath).
- **Streaming client (`TranscribeStreamingAsyncClient`):** Uses AWS SDK's default `NettyNioAsyncHttpClient` (`2.30.38`, on `runtime` classpath) supporting HTTP/2 bidirectional event-stream.
- **Lifecycle:** Each client owns its internal HTTP client and is closed cleanly on Spring shutdown via `destroyMethod = "close"`.

---

## 3. Verification Results

- `.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`:
  - `Tests run: 143, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS** (139 existing + 4 new `AwsServiceClientsConfigTests`).
- No live AWS service calls or billable operations were executed.
