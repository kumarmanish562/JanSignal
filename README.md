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
- **Planned (Phase 11+):** Amazon S3 (audio storage), Amazon Transcribe, Amazon Bedrock, Amazon Translate, React/TypeScript frontend, CloudWatch, production IAM.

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
- **Ordinary Suite:** `125` passed, `0` failures, `0` errors, `0` skipped (`BUILD SUCCESS`).
- **DynamoDB Local Integration Suite (`*IT`):** `35` executed, `34` passed, `0` failures, `1` error (`DynamoDbLocalConnectivityIT` `describeTable` timeout at `15000ms` during full-suite run; passes `1/1` standalone).
- **Combined:** `159 / 160` passing.
- **Simulated Data Disclaimer:** All railway, airport, hospital, university, wedding, and festival announcements in tests and scripts are simulated demonstration fixtures.

## 6. Documentation Index
- [Phase 8 Authentication & Cognito Verification](docs/security/03-phase8-authentication-verification.md)
- [Phase 9 Backend Acceptance Report](docs/testing/phase9-backend-acceptance.md)
