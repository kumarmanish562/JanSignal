# Milestone 12.7 — AWS Configuration Integration Testing, Resilience Verification and Regression Recovery

**Status:** CONDITIONAL PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Effective AWS Client Network Settings

- **Synchronous clients (`S3Client`, `TranscribeClient`, `TranslateClient`):** `apiCallTimeout=45s`, `apiCallAttemptTimeout=15s`, `StandardRetryStrategy(maxAttempts=3)` via `ApacheHttpClient` (`2.30.38` `runtime`).
- **Bedrock (`BedrockRuntimeClient`):** `apiCallTimeout=120s`, `apiCallAttemptTimeout=45s`, `StandardRetryStrategy(maxAttempts=3)`.
- **Transcribe Streaming (`TranscribeStreamingAsyncClient`):** `apiCallTimeout=60s` (`streamingTimeout`) via `NettyNioAsyncHttpClient` (`2.30.38` `runtime`, HTTP/2).

---

## 2. DynamoDB Local Investigation

- **Container:** `jansignal-dynamodb-local` (`2.5.3`) up 25 hours, `127.0.0.1:8000` reachable (`TcpTestSucceeded: True`).
- **Targeted run (`.\mvnw.cmd -o test -Dtest=DynamoDbLocalConnectivityIT`):** Failed (`Tests run: 1, Errors: 1`, `ApiCallTimeoutException: 15000 millis` at `describeTable`).
- **Full integration suite (`.\mvnw.cmd -o test "-Dtest=*IT" "-Dgroups=dynamodb-local"`):** `Tests run: 35, Failures: 0, Errors: 1, Skipped: 0` (34 passed; `DynamoDbLocalConnectivityIT` timed out).
- **Finding:** All 34 other DynamoDB Local integration tests pass against the same container; `DynamoDbLocalConnectivityIT` times out even when run in isolation.

---

## 3. Ordinary Regression & Security Assessment

- **Ordinary regression (`.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`):** `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**.
- **Dependency security:** All AWS SDK v2 modules are aligned at `2.30.38` via `software.amazon.awssdk:bom`; no automated CVE scanner (e.g., OWASP Dependency-Check) is configured in `pom.xml`.
