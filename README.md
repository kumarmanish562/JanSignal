# JanSignal

**Every Voice. Every Language. Every Person.**  
*AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

**Team:** NobiTech (`8XKRT5`) · **Project Leader:** Manish Kumar · **Hackathon:** AWS Winter Hacks 2026

---

## 1. Overview & Core Innovation
JanSignal is a universal, multi-tenant public announcement and accessibility platform built as a **Java 21 + Spring Boot modular monolith** backed by **Amazon DynamoDB (Single-Table Design)** and **Amazon Cognito**.

Its primary innovation is **Intelligent Announcement Reconciliation**:
- Rather than blindly overwriting announcements when new messages arrive, JanSignal normalizes structured operational facts, discovers authoritative owners via strongly consistent `SUBJLOCK` + `GSI2`, and classifies incoming updates (`EXACT_DUPLICATE`, `SEMANTIC_DUPLICATE`, `COMPATIBLE_UPDATE`, `CONTRADICTION`, `CORRECTION_CANDIDATE`, `STALE_INFORMATION`, `AMBIGUOUS`).
- **Example (Simulated):** *Train 12855* is published on **Platform 2** (Version 1). A correction arrives for **Platform 4** (Version 2). JanSignal flags `CORRECTION_CANDIDATE`, preserves Platform 2 publicly until an authorized human verifier approves `APPROVE_SUPERSESSION`, and atomically supersedes Version 1 (`SUPERSEDED`) with Version 2 (`PUBLISHED`).

## 2. Supported Domains (Equal First-Class Support)
| Domain | Subject Types | Example Scenario |
|---|---|---|
| **Railway** | `TRAIN`, `GENERAL` | Platform 2 → Platform 4 (`PLATFORM_CHANGE`) |
| **Airport** | `FLIGHT`, `GENERAL` | Gate A12 → Gate B6 (`GATE_CHANGE`) |
| **Hospital** | `CLINIC`, `TOKEN`, `GENERAL` | Room 12 → Room 18 (`QUEUE_UPDATE`) |
| **University** | `COURSE`, `EXAM`, `GENERAL` | Hall A → Hall C (`SCHEDULE_UPDATE`) |
| **Wedding** | `CEREMONY`, `EVENT`, `GENERAL` | Hall 1 → Hall 2 (`SCHEDULE_UPDATE`) |
| **Festival** | `STAGE`, `PERFORMANCE`, `GENERAL` | Stage A → Stage B (`SCHEDULE_UPDATE`) |

*(Extensible via `DomainPolicyRegistry` / `CUSTOM` domain namespace; persistent dynamic domain config is planned.)*

## 3. Architecture & Technology Stack
- **Implemented Backend:** Java 21 (Amazon Corretto), Spring Boot 4.2.0, Spring Security OAuth2 Resource Server (Cognito RS256 JWT), AWS SDK v2 (`2.30.38`) DynamoDB Enhanced Client, RFC 9457 `ProblemDetail`, HMAC-SHA256 `CursorCodec`, Durable Reconciliation Outbox (`ReconciliationWorkItem`) + `@Scheduled` Worker (`ReconciliationWorkScheduler`).
- **Phase 11 (Completed):** AWS IAM Identity Center (`ap-south-1`), `jansignal-dev` SSO identity with MFA, and least-privilege `JanSignalDeveloperAccess` inline IAM policy ([Phase 11.1](docs/security/phase11-1-aws-security-foundation-assessment.md), [Phase 11.2](docs/security/phase11-2-secure-aws-development-identity.md)).
- **Phase 12 (Completed):** AWS SDK v2 (`2.30.38`) foundation — centralized `AwsServicesProperties`, environment-isolated `AwsCredentialsConfig` (`LOCAL`/`DEVELOPMENT`/`PRODUCTION`), conditional `AwsServiceClientsConfig` (`S3`, `Transcribe`, `TranscribeStreaming`, `BedrockRuntime`, `Translate`), `ApacheHttpClient`/`NettyNioAsyncHttpClient` transport & `StandardRetryStrategy`, and `AwsExceptionClassifier` ([Phase 12.8 Closure](docs/architecture/phase12-8-aws-sdk-foundation-milestone-closure.md)).
  - **Verified Baseline:** `155` ordinary tests passed, `35` DynamoDB Local integration tests passed, `1` opt-in Java SDK STS SSO test passed (`191` across separate runs).
- **Phase 13 (CONDITIONAL PASS):** Cloud DynamoDB table `jansignal-dev-core` (`ap-south-1`, `PAY_PER_REQUEST`, `ACTIVE`) provisioned and verified for connectivity (`1/1`), CRUD/conditional writes/transactions/rollback (`1/1`), and 6-domain workflow observations ([Phase 13 Closure](docs/architecture/phase13-dynamodb-milestone-closure.md)).
- **Phase 14 (PASS):** Private S3 bucket `jansignal-dev-audio-714652266520` (`ap-south-1`) provisioned & live verified (`S3CloudUploadIT` `1/1`), secure audio upload API (`POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/audio/upload`), and durable DynamoDB `AudioUploadRepository` persistence ([Phase 14 Doc](docs/architecture/phase14-s3-audio-upload-implementation.md)).
- **Phase 15 (PASS):** Amazon Transcribe batch API (`POST/GET /api/v1/operator/tenants/{tenantId}/venues/{venueId}/transcriptions`, `en-IN`/`en-US`/`hi-IN`, durable `TranscriptionJobRepository`, deterministic job names, live end-to-end S3 + DynamoDB + Transcribe verified) ([Phase 15 Doc](docs/architecture/phase15-amazon-transcribe-batch-integration.md)).
- **Phase 16 (CONDITIONAL PASS — Live Converse Verified):** Amazon Bedrock Nova Lite (`apac.amazon.nova-lite-v1:0`) structured extraction API (`POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/extractions`) with deterministic Java normalization/validation, 6-domain support, prompt-injection delimiters, and mandatory operator review. Live call extracted `RAILWAY` / `TRAIN` / `12855` with `scheduledTime=null`; `location` returned `null` (prompt tightened post-run; not re-executed) ([Phase 16 Doc](docs/architecture/phase16-bedrock-structured-extraction.md)).
- **Phase 17 (PASS — Backend MVP Complete):** Amazon Translate (`en`/`hi`) with version-bound DynamoDB `AnnouncementTranslationRepository`, fingerprint deduplication, graceful `UNAVAILABLE` failure handling, extraction prompt polish, and [Frontend API Integration Reference](docs/api/frontend-api-integration-reference.md) ([Phase 17 Doc](docs/architecture/phase17-translation-and-backend-mvp-integration.md)).
- **Phase 18 (PASS):** React 19 + TypeScript + Vite + Tailwind CSS v4 frontend (`frontend/`) with Cognito PKCE S256 login, guided Audio/Transcribe/Bedrock/Review/Submit workflow, Verification Queue, Conflict Resolution & Supersession, Version History, QR generation, and accessible 11-language Public Venue Feed (`/venue/:publicVenueId`) backed by version-aware cached translation overlay in `PublicAnnouncementController` ([Phase 18 Doc](docs/architecture/phase18-react-frontend-mvp.md)).
- **Multilingual Coverage (AWS-Only):** JanSignal supports multilingual announcement translation across 11 languages using Amazon Translate (`en, hi, bn, gu, kn, ml, mr, pa, ta, te, ur` with Urdu RTL support), with Amazon Transcribe (`en-IN, en-US, hi-IN`) for speech recognition and Amazon Bedrock Nova Lite for structured information extraction.
- **Next (Phase 19):** AWS deployment & final end-to-end live demonstration.

## 4. Local Development & Testing (Windows PowerShell)
### Start DynamoDB Local & Backend
```powershell
# 1. DynamoDB Local (Docker container jansignal-dynamodb-local on 127.0.0.1:8000)
docker start jansignal-dynamodb-local

# 2. Run Backend with local profile + Cognito
cd M:\SpringBoot\Project\JanSignal\backend
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=local"
```
### Run Automated Tests
```powershell
cd M:\SpringBoot\Project\JanSignal\backend
.\mvnw.cmd clean verify "-DexcludedGroups=dynamodb-local"
.\mvnw.cmd test "-Dtest=*IT" "-Dgroups=dynamodb-local"
```
### Real Cognito PKCE & Lifecycle Utilities (`scripts/`)
- `scripts/verify-cognito-pkce.ps1`: Local-only PKCE `S256` login & `/api/v1/auth/me` verification.
- `scripts/provision-local-operator.ps1`: Conditional local DynamoDB operator/tenant/venue setup.
- `scripts/verify-cognito-lifecycle.ps1`: Full real-Cognito announcement lifecycle + reconciliation + supersession verification (`-ResumeAnnouncementId` supported).

## 5. Current Verification Status
- **Ordinary Suite (`-DexcludedGroups=dynamodb-local,aws-sso,dynamodb-cloud,s3-cloud,transcribe-cloud,bedrock-cloud,translate-cloud`):** `181` passed, `0` failures, `0` errors, `0` skipped (`BUILD SUCCESS`).
- **DynamoDB Local Integration Suite (`*IT`):** Latest run (Phase 13.8.4) `35` executed, `33` passed, `0` failures, `2` errors (`15000 ms` `ApiCallTimeoutException` under load); prior baseline (Phase 12.7.3) was `35/35` passing.
- **Cloud Integration (Opt-In):** `AwsStsAuthenticationIT` `1/1`, `DynamoDbCloudConnectivityIT` `1/1`, `DynamoDbCloudPersistenceIT` `1/1` passed. `JanSignalCloudDomainPersistenceIT` errored `6/6` in `finally` cleanup (bug fixed, re-run deferred; see [Phase 13 Closure](docs/architecture/phase13-dynamodb-milestone-closure.md)).
- **Simulated Data Disclaimer:** All railway, airport, hospital, university, wedding, and festival announcements in tests and scripts are simulated demonstration fixtures.

## 6. Documentation Index
- [Phase 8 Authentication & Cognito Verification](docs/security/03-phase8-authentication-verification.md)
- [Phase 9 Backend Acceptance Report](docs/testing/phase9-backend-acceptance.md)
- [Phase 12 AWS SDK Foundation Closure](docs/architecture/phase12-8-aws-sdk-foundation-milestone-closure.md)
- [Phase 13 Cloud DynamoDB Conditional Closure](docs/architecture/phase13-dynamodb-milestone-closure.md)
