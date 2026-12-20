# Milestone 12.8 — AWS SDK Foundation Milestone Closure

**Status:** PASS (Scoped AWS SDK Foundation)  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1` | **Spring Boot:** `4.2.0` | **AWS SDK BOM:** `2.30.38` | **Region:** `ap-south-1`

---

## 1. Architecture Overview

```mermaid
flowchart LR
    Props["AwsServicesProperties / DynamoDbProperties"] --> Validator["AwsEnvironmentIsolationValidator"]
    Props --> Creds["AwsCredentialsConfig"]
    Creds -->|LOCAL| Static["StaticCredentialsProvider"]
    Creds -->|DEVELOPMENT| Profile["ProfileCredentialsProvider (jansignal-dev)"]
    Creds -->|PRODUCTION| EC2["InstanceProfileCredentialsProvider"]
    Creds --> Clients["AwsServiceClientsConfig & DynamoDbConfig"]
    Clients --> Sync["ApacheHttpClient (S3, Transcribe, Bedrock, Translate, DynamoDB)"]
    Clients --> Async["NettyNioAsyncHttpClient (TranscribeStreamingAsyncClient, maxAttempts=1)"]
    Clients --> Classifier["AwsExceptionClassifier & AwsSanitizedError"]
```

---

## 2. AWS Service Readiness Matrix

| Service | Status | Notes |
| :--- | :--- | :--- |
| **DynamoDB** | Local verified; Cloud pending | `DynamoDbClient` & `DynamoDbEnhancedClient` configured; `35/35` Local ITs passed; `jansignal-dev-core` provisioning pending (Milestone 13). |
| **S3** | Client configured; Integration pending | `S3Client` conditional bean configured; `jansignal-dev-audio-714652266520` provisioning & object I/O pending. |
| **Transcribe** | Clients configured; Integration pending | `TranscribeClient` & `TranscribeStreamingAsyncClient` (`maxAttempts=1`, `60s` session timeout) configured; functional audio integration pending. |
| **Bedrock** | Client configured; CLI verified | `BedrockRuntimeClient` (`45s`/`120s`, `apac.amazon.nova-lite-v1:0`) configured; Java structured extraction pending. |
| **Translate** | Client configured; CLI verified | `TranslateClient` (`en`, `hi`) configured; Java translation & Hindi Unicode verification pending. |
| **Polly / CloudWatch** | Deferred | Excluded from Milestone 12 scope. |
| **Cognito** | Preserved | Existing OAuth2 Resource Server & PKCE verification unchanged. |

---

## 3. Development Authentication Workflow

```powershell
aws sso login --profile jansignal-dev
aws sts get-caller-identity --profile jansignal-dev
cd M:\SpringBoot\Project\JanSignal\backend
.\mvnw.cmd -o test -Dtest=AwsStsAuthenticationIT
```

---

## 4. Verified Testing Evidence (191 Passing Across Separate Runs)

- **Ordinary regression (`.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`):** `155` executed, `155` passed, `0` failures, `0` errors, `0` skipped.
- **DynamoDB Local integration (`.\mvnw.cmd -o test "-Dtest=*IT" "-Dgroups=dynamodb-local"`):** `35` executed, `35` passed, `0` failures, `0` errors, `0` skipped.
- **Java SDK STS authentication (`.\mvnw.cmd -o test -Dtest=AwsStsAuthenticationIT`):** `1` executed, `1` passed, `0` failures, `0` errors, `0` skipped.

---

## 5. Technical Debt & Remaining Limitations

| Item | Severity | Target Milestone | Status |
| :--- | :--- | :--- | :--- |
| Automated dependency CVE scanner not configured | Medium | Milestone 13+ / CI | Open |
| SDK-level `AWS_ENDPOINT_URL` requires host-level control | Low | Deployment | Documented |
| EC2 `InstanceProfileCredentialsProvider` not live verified | Medium | Deployment | Pending EC2 |
| Runtime worker contention performance verification | Medium | Milestone 13+ | Pending |
| Streaming session limited to 60s; cancellation/backpressure untested | Medium | Audio/Transcribe Milestone | Deferred |
| Transaction response-loss fault-injection verification | Medium | Milestone 13+ | Pending |
| Functional S3, Transcribe, Bedrock, Translate Java integration | High | Milestone 13+ | Pending |
