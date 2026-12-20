# Milestone 12.6 — AWS Network Resilience, Timeouts, Retry Strategies and Exception Handling

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Timeout Configuration Matrix

| Scope | Property | Default | Validation |
| :--- | :--- | :--- | :--- |
| **Network (Sync)** | `jansignal.aws.network.connect-timeout` | `5s` | Positive `Duration` |
| **Network (Sync)** | `jansignal.aws.network.connection-acquisition-timeout` | `5s` | Positive `Duration` |
| **Network (Sync)** | `jansignal.aws.network.socket-timeout` | `30s` | Positive `Duration` |
| **Network (Sync)** | `jansignal.aws.network.api-call-attempt-timeout` | `15s` | `> 0`, `<= apiCallTimeout` |
| **Network (Sync)** | `jansignal.aws.network.api-call-timeout` | `45s` | `> 0` |
| **Network (Retry)** | `jansignal.aws.network.max-attempts` | `3` | `1..5` (includes initial attempt) |
| **Network (Pool)** | `jansignal.aws.network.max-connections` | `50` | `1..500` |
| **Streaming** | `jansignal.aws.network.streaming-timeout` | `60s` | Positive `Duration` |
| **Bedrock** | `jansignal.aws.bedrock.api-call-attempt-timeout` | `45s` | `> 0`, `<= bedrock.apiCallTimeout` |
| **Bedrock** | `jansignal.aws.bedrock.api-call-timeout` | `120s` | `> 0` |

---

## 2. AWS SDK Retry Strategy & Durable Boundaries

- **SDK-level retries:** Configured via `StandardRetryStrategy.builder().maxAttempts(maxAttempts).build()` (exponential backoff with jitter, bounded attempts, throttling & 5xx handling).
- **Durable business-job retries:** Handled separately by `RetryBackoffPolicy` and `ReconciliationWorkScheduler` with worker leases, claim fencing, and idempotency.
- **Boundary:** SDK retries handle transient HTTP/network/throttling errors within a single call; `ApiCallTimeoutException` is classified as `UNKNOWN_OUTCOME` and must not be blindly retried.

---

## 3. Exception Classification Matrix (`AwsExceptionClassifier`)

| Classification | Triggers |
| :--- | :--- |
| `RETRYABLE` | `ThrottlingException`, `5xx`, `ApiCallAttemptTimeoutException`, `SdkClientException` (`retryable` or `IOException` cause) |
| `NON_RETRYABLE` | `ValidationException`, `BadRequestException`, `ResourceNotFoundException`, `NoSuchBucket`, `NoSuchKey`, `4xx` |
| `AUTHENTICATION_REQUIRED` | `AccessDeniedException`, `ExpiredTokenException`, `InvalidClientTokenId`, `SignatureDoesNotMatch` |
| `UNKNOWN_OUTCOME` | `ApiCallTimeoutException` |
| `CANCELLED` | `CancellationException` |

`AwsExceptionClassifier.sanitize(...)` returns `AwsSanitizedError(service, operation, errorCode, requestId, classification)` without exposing credentials, tokens, or raw prompts.

---

## 4. Regression Results

- `.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`:
  - `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS** (150 existing + 5 new `AwsExceptionClassifierTests`).
