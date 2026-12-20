# Milestone 12.7.3 — Final AWS SDK Resilience, Lifecycle and Dependency Security Verification

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Effective HTTP Configuration

- Added direct `software.amazon.awssdk:apache-client` and `software.amazon.awssdk:netty-nio-client` dependencies to `backend/pom.xml` (aligned at `2.30.38` via BOM).
- Wired `ApacheHttpClient.builder()` (`connectionTimeout`, `connectionAcquisitionTimeout`, `socketTimeout`, `maxConnections`) into `S3Client`, `TranscribeClient`, `BedrockRuntimeClient`, and `TranslateClient`.
- Wired `NettyNioAsyncHttpClient.builder()` (`connectionTimeout`, `connectionAcquisitionTimeout`, `maxConcurrency`) into `TranscribeStreamingAsyncClient`.

## 2. Streaming Transcription Safety

- `streamingTimeout=60s` is configured as `apiCallTimeout` (total session timeout) on `TranscribeStreamingAsyncClient`.
- `StandardRetryStrategy.builder().maxAttempts(1).build()` is configured on `TranscribeStreamingAsyncClient` to prevent automatic SDK retries or replay of partially consumed audio streams.

## 3. Unknown Transaction Outcome & Worker Safety

- `AwsExceptionClassifier` classifies `ApiCallTimeoutException` as `UNKNOWN_OUTCOME`.
- `ReconciliationWorkRecoveryService` and `ReconciliationWorkScheduler` use idempotent `ReconciliationWorkItem` state transitions, worker leases, claim fencing, and DynamoDB conditional writes.

## 4. Endpoint Override & Dependency Security

- `AWS_ENDPOINT_URL` / JVM system-property overrides are outside Spring property binding and must be controlled at the host/container deployment level.
- All AWS SDK v2 modules are aligned at `2.30.38`; no automated CVE scanner (e.g., OWASP Dependency-Check) is configured in `pom.xml` (limitation documented).

## 5. Regression Results

- **Ordinary regression (`.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`):** `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**.
- **DynamoDB Local integration (`.\mvnw.cmd -o test "-Dtest=*IT" "-Dgroups=dynamodb-local"`):** `Tests run: 35, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**.
