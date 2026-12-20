# JanSignal 2.0 — Milestone 28 Release Readiness Report

## 1. Completed & Verified Functionality

- **Authentication & JWT Security**: `CognitoJwtConfig` enforces RS256 JWKS verification, issuer validation, non-null `exp`, non-blank `sub`, `token_use=access`, and `client_id` matching; `SecurityConfig` permits only explicit public GET routes (`/actuator/health`, `/api/v1/public/languages`, `/api/v1/public/venues/*` feed/events/audio) and requires authentication for all operator, administration, analytics, audit, translation, speech, and reconciliation routes.
- **Tenant & Venue Authorization**: `VenueAuthorizationService` enforces active tenant, active venue, active operator membership, role checks, and assigned `venueIds`. `TenantAdministrationService` now enforces `requireActiveTenant` on `createVenue`, `updateVenue`, and `upsertOperator`.
- **Atomic Administration Transactions**: Added `VenueAdministrationTransactionRepository` using DynamoDB `TransactWriteItems` with `attribute_not_exists(PK)` on both `VenueItem` and `PublicVenueLookupItem` during `createVenue`, and `attribute_exists(PK) AND revision = :expectedRev` during `updateVenue`.
- **AI Cost, Provenance & S3 Audio Hardening**:
  - `AnnouncementTranslationService` and `SpeechSynthesisService` coalesce concurrent duplicate requests per `(tenantId, venueId, announcementId, versionNumber, language)` via single-instance per-key synchronization.
  - `BedrockExtractionService` enforces `MAX_INPUT_LENGTH = 2000`, prompt-injection delimiters (`<untrusted_announcement_data>`), and server-side transcript lookup via `TranscriptionService.getCompletedTranscriptForTenant` when `transcriptionId` is supplied.
  - `SpeechSynthesisService.loadPublicAudioBytes` catches `NoSuchKeyException` and 404 `S3Exception` (e.g., after S3 lifecycle expiration) and returns HTTP 404 `ResourceNotFoundException` without regenerating audio from anonymous requests. `jansignal.aws.polly.enabled` remains `false` by default.
- **SSE Reliability**: `PublicFeedSseBroker.subscribe` enforces `MAX_GLOBAL_CONNECTIONS` (500) atomically via CAS loop and `MAX_CONNECTIONS_PER_VENUE` (100) under per-venue synchronization; `PublicFeedChangeEvent` is emitted after DynamoDB transactions commit.
- **Monitoring & CloudWatch Preparation**: Low-cardinality Micrometer metrics (`jansignal.sse.connections.active`, `jansignal.publication.events`, `jansignal.analytics.requests`), `/actuator/health` with `show-details=never`, CloudWatch Agent config (`infrastructure/cloudwatch/amazon-cloudwatch-agent.json`), and Milestone 29 deployment templates (`application-demo.properties`, `infrastructure/deployment/*`).

## 2. Automated Test & Audit Results

- **Backend Ordinary Regression (`mvnw -o verify`)**: `203` tests run, `0` failures, `0` errors, `0` skipped (`BUILD SUCCESS`, excluding `dynamodb-local,aws-sso,dynamodb-cloud,s3-cloud,transcribe-cloud,bedrock-cloud,translate-cloud`). Repackaged `backend/target/jansignal-0.0.1-SNAPSHOT.jar`.
- **Frontend Build & Vitest**: `tsc -b && vite build` succeeded; `vitest run` passed `11` test files (`16` tests, `0` errors).
- **Frontend Dependency Audit**: `npm audit --omit=dev` reported `0` production runtime vulnerabilities; `npm audit` reported `3` dev-only vulnerabilities (`1` moderate, `2` critical in `vitest` / `@vitest/mocker` / `tinypool`).
- **Backend Dependency Audit**: No offline OWASP NVD database is configured for Maven in this environment; full CVE scan of `backend/pom.xml` transitive dependencies was not executed.
- **DynamoDB Local Integration Tests**: Not executed during Milestone 28 because the Docker Desktop daemon (`dockerDesktopLinuxEngine`) was not running.

## 3. Findings Classification

### P0 — Release Blockers
- **None** for a controlled hackathon/demo release (subject to verifying Docker/DynamoDB Local ITs if local container testing is required before EC2 deploy).

### P1 — Important Limitations
1. **Single-instance in-memory concurrency controls**: `PublicFeedSseBroker` connection limits and `AnnouncementTranslationService` / `SpeechSynthesisService` in-flight coalescing locks are per-JVM (single-instance). Horizontal scaling requires Redis or DynamoDB distributed locking.
2. **DynamoDB Local ITs not re-run in Milestone 28**: Docker Desktop daemon was offline, so `ReconciliationAndSupersessionApiIT` and `CrossAggregateReconciliationIT` were not executed in this milestone.
3. **Maven CVE audit unverified**: Offline environment lacked an OWASP Dependency-Check NVD feed.
4. **S3/Polly & Transcribe live cloud tests not re-run**: Avoided billable cloud writes during freeze.

### P2 — Post-Hackathon Improvements
1. Distributed rate limiting and SSE fan-out (e.g., Redis/ElastiCache) for multi-instance deployments.
2. Automated CI/CD pipeline with OWASP Dependency-Check and Trivy container scanning.
3. Formal penetration testing, WCAG 2.1 AA accessibility certification, and production WAF rules.

## 4. Deployment Prerequisites & AWS Permissions (Milestone 29)

- **EC2 Instance Role**: DynamoDB (`jansignal-dev-core`), S3 (`jansignal-dev-audio-714652266520`, prefix `audio/*`), Transcribe (`jansignal-dev-*`), Bedrock (`apac.amazon.nova-lite-v1:0`), Translate (`TranslateText`), and CloudWatch Logs (`/jansignal/dev/backend`).
- **Cognito**: Update App Client callback/logout URLs to match the Amplify HTTPS domain (`amplify.env.example`).
- **Nginx & systemd**: Deploy `infrastructure/deployment/nginx-jansignal.conf` (TLS + SSE `proxy_buffering off`), `jansignal-backend.service`, and `jansignal-backend.env.example` with `SPRING_PROFILES_ACTIVE=demo`.
