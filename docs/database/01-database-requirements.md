# JanSignal — Universal Database Requirements Analysis (Step 4.1)

**Document Status:** Draft for Milestone 4, Step 4.1  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Database:** Amazon DynamoDB  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

JanSignal is a universal, multi-tenant, AI-powered public announcement and accessibility platform. It transforms spoken or written public announcements into verified, structured, multilingual, and actionable digital information.

The core innovation of JanSignal is **intelligent announcement reconciliation, verification, versioning, and safe supersession** across any public venue domain—including **Railways, Airports, Hospitals, Universities, Weddings, and Festivals**—without redesigning the core announcement architecture.

This document defines the **conceptual database requirements** for JanSignal prior to any DynamoDB table design, key schema implementation, or repository coding (which belong to Step 4.2 and later). It establishes:

- Clear boundaries between what belongs in **Amazon DynamoDB** versus other AWS services (Amazon Cognito, Amazon S3, etc.).
- A **universal conceptual entity model** (13 entities) distinguishing standalone persistence entities from embedded value objects.
- **Domain-agnostic + configuration-driven** support for all six target domains and future domains.
- **Numbered Functional Requirements (`DB-FR-*`)**, **Non-Functional Requirements (`DB-NFR-*`)**, and **Business Rules (`DB-BR-*`)**.
- **Announcement lifecycle**, **data classification & retention**, and **4-day hackathon MVP scoping**.

---

## 2. Existing Repository Findings

Inspection of `M:\SpringBoot\Project\JanSignal` confirms the following completed foundation (Milestones 1–3):

- **Build & Runtime:** Maven Wrapper (`mvnw`, `mvnw.cmd`), Java 21, Spring Boot `4.2.0`, Lombok.
- **Architecture:** Feature-based modular monolith under `com.nobitech.jansignal`.
  - Existing packages: `common.exception` (`GlobalExceptionHandler`, `ResourceNotFoundException`, `BusinessConflictException`), `config` (`SecurityConfig`).
  - Planned feature packages documented in `backend/ARCHITECTURE.md`: `auth`, `venue`, `announcement`, `reconciliation`, `publication`, `audit`, `transcription`, `extraction`, and `translation`.
- **Security Foundation:** `SecurityConfig.java` configures Spring Security as an OAuth2 JWT Resource Server when `spring.security.oauth2.resourceserver.jwt.issuer-uri` is set (planned: AWS Cognito). When unset, it **fails closed** (returns `401` on all routes except `GET /actuator/health` and `/actuator/health/**`).
- **Error Handling & Configuration:** `application.properties` hides stack traces, exception messages, and binding errors from HTTP responses (`ProblemDetail` via `GlobalExceptionHandler`). Profiles exist for `local`, `development`, and `production`.
- **Tests:** `FoundationIntegrationTests.java` verifies health endpoint access, fail-closed `401` behavior, and `ProblemDetail` mapping for 404, 409, and 400.
- **Database Status:** No AWS SDK or DynamoDB dependencies exist in `backend/pom.xml` yet.

**Key Constraints from Existing Foundation:**
1. Database persistence must align with the modular monolith package boundaries (`venue`, `announcement`, `reconciliation`, `publication`, `audit`, `translation`, etc.).
2. Authentication credentials are never stored in the application or database; Cognito JWTs provide identity (`sub`, claims).
3. Error responses must never leak internal database details, stack traces, or personal data.

---

## 3. Database Responsibilities

JanSignal uses **Amazon DynamoDB** as its primary operational data store, while delegating binary storage and authentication to specialized AWS services.

| Data Category | Primary Store | Rationale |
| :--- | :--- | :--- |
| **Structured announcement information** | **Amazon DynamoDB** | Low-latency, serverless, multi-tenant key-value/document access for drafts, verified content, and public feeds. |
| **Audio files (raw recordings, synthesized TTS)** | **Amazon S3** (referenced by URI/key in DynamoDB) | Audio binaries can be megabytes in size and exceed DynamoDB's 400 KB item limit. Storing binaries in S3 keeps DynamoDB items small, fast, and cost-effective. |
| **Authentication credentials (passwords, MFA secrets, refresh tokens)** | **Amazon Cognito** | Credentials must **never** be stored in DynamoDB. Cognito handles password hashing, MFA, and JWT issuance. |
| **Operator memberships (tenant/venue roles)** | **Amazon DynamoDB** | Cognito handles *who* the user is (authentication); DynamoDB stores *what* tenants/venues they belong to and their role (authorization). |
| **Announcement versions** | **Amazon DynamoDB** | Immutable historical snapshots of announcement content and verification state. |
| **Current publication state** | **Amazon DynamoDB** | Fast-read pointer/projection to the single authoritative published version per announcement for public feeds. |
| **Audit records** | **Amazon DynamoDB** | Append-only trail of who created, verified, rejected, corrected, superseded, or withdrew an announcement. |
| **Translation records** | **Amazon DynamoDB** | Version-specific localized text (and optional S3 audio URI) keyed to an announcement version and language code. |
| **Processing job metadata** | **Amazon DynamoDB** | Tracks async AI transcription, extraction, and translation job status, retries, and S3/result references. |

---

## 4. Universal Product Scope

JanSignal must support **all six domains equally**—Railways, Airports, Hospitals, Universities, Weddings, and Festivals—and allow new domains to be added via validated `DomainConfiguration` without changing the core announcement schema.

### 4.1 Universal vs. Domain-Specific Attributes

- **Universal Attributes (Core):** `tenantId`, `venueId`, `domainType`, `announcementId`, `versionNumber`, `category` (e.g., `DELAY`, `GATE_CHANGE`, `EMERGENCY`, `SCHEDULE_UPDATE`, `GENERAL`), `priority` (`LOW`, `NORMAL`, `HIGH`, `CRITICAL`), `title`, `summary`, `body`, `effectiveFrom`, `expiresAt`, `language`, `verificationStatus`, `publicationStatus`.
- **Domain-Specific Attributes (Validated Payload Map):** Stored in a structured `domainAttributes` map validated against the venue's `DomainConfiguration` (e.g., `platformNumber` for Railways, `gateNumber` for Airports, `wardName` for Hospitals).

### 4.2 Realistic Fictional Examples Across All Six Domains

1. **Railways:** *"Train 12951 Mumbai Rajdhani Express to New Delhi is delayed by 35 minutes and will now depart from Platform 4 instead of Platform 2."*
   - Subject: `TRAIN:12951` | Occurrence: `2026-12-17` | Domain Attrs: `trainNumber=12951`, `platform=4`, `delayMinutes=35`.
2. **Airports:** *"Flight AI-402 to Bengaluru is now boarding at Gate B12; previous Gate B08 is closed."*
   - Subject: `FLIGHT:AI-402` | Occurrence: `2026-12-17` | Domain Attrs: `flightNumber=AI-402`, `gate=B12`, `terminal=T2`.
3. **Hospitals:** *"Outpatient Orthopedic Clinic in Block C, Room 204 is experiencing a 20-minute delay due to an emergency consultation."* (No patient PII!)
   - Subject: `CLINIC:ORTHO-OPD` | Occurrence: `2026-12-17-AM` | Domain Attrs: `department=Orthopedics`, `block=C`, `room=204`.
4. **Universities:** *"CS-301 Data Structures lecture scheduled for 10:00 AM has been moved from Hall A to Lecture Theatre 3."*
   - Subject: `COURSE:CS-301` | Occurrence: `2026-12-17T10:00` | Domain Attrs: `courseCode=CS-301`, `building=Main`, `room=LT-3`.
5. **Weddings:** *"The Sangeet ceremony for the Sharma–Verma Wedding will begin at 7:30 PM in the Garden Pavilion; shuttle service starts at 6:45 PM from the Main Lobby."*
   - Subject: `EVENT:SANGEET` | Occurrence: `2026-12-17` | Domain Attrs: `ceremony=Sangeet`, `location=Garden Pavilion`.
6. **Festivals:** *"Main Stage performance by Indie Folk Collective is rescheduled to 9:00 PM due to sound check."*
   - Subject: `STAGE:MAIN` | Occurrence: `2026-12-17-NIGHT` | Domain Attrs: `stageName=Main Stage`, `performer=Indie Folk Collective`.

### 4.3 Subject Identity vs. Occurrence Identity

Recurring services (e.g., daily Train `12951`, daily Flight `AI-402`, weekly `CS-301` lecture) share the same **Subject Identity** (`subjectType` + `subjectIdentifier`), but each scheduled run is a distinct **Occurrence Identity** (`occurrenceKey`, such as service date or session timestamp).
- **Why this matters:** A delay announcement for *today's* Train `12951` must **not** accidentally reconcile with or supersede *yesterday's* Train `12951` announcement.

### 4.4 General Announcements Without a Service/Event Identifier

Venues frequently issue general announcements (e.g., *"Drinking water fountains near Gate 3 are temporarily out of service"*, *"Severe weather advisory for all outdoor stages"*).
- For these, `SubjectReference` uses `subjectType = GENERAL` and a venue-scoped topic or `null` identifier, and reconciliation relies on semantic similarity + time window + operator confirmation rather than exact service/event ID matching.

### 4.5 Privacy Guardrail

In **Hospitals** (and all domains), JanSignal must **never** store or expose real patient names, medical record numbers, or unnecessary personal data. Announcements must reference only public operational units (e.g., department, ward, room, token range).

---

## 5. Tenant and Venue Model

JanSignal is strictly multi-tenant:
- **Tenant:** The top-level organization (e.g., *Western Railway Zone*, *Apollo Hospitals Group*, *IIT Delhi*, *Sharma–Verma Wedding Planners*).
- **Venue:** A physical or logical location owned by a Tenant (e.g., *Mumbai Central Station*, *Indira Gandhi International Airport T3*, *Main Campus*).
- **Isolation:** Every operational record (`Announcement`, `AnnouncementVersion`, `CurrentPublication`, `ReconciliationRecord`, `AuditEvent`, `Translation`, `ProcessingJob`) is scoped to a `tenantId` and `venueId`. Cross-tenant data access is strictly forbidden.

---

## 6. Conceptual Entity Catalog

Below are the 13 conceptual entities, distinguishing **Standalone Persistence Entities** (stored as independent DynamoDB items) from **Embedded Value Objects** (stored inside parent items).

### 6.1 Standalone Persistence Entities

| Entity | Purpose & Responsibilities | Required Attributes | Optional Attributes | Relationships | Ownership & Lifecycle | Mutability & Sensitivity | Priority |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **Tenant** | Represents a subscribing organization; root isolation boundary. | `tenantId`, `name`, `status`, `createdAt` | `contactEmail`, `planTier`, `updatedAt` | Has many `Venue`, `OperatorMembership` | System/Admin; Active → Suspended/Archived | Mutable metadata; Internal operational | **Day 1** |
| **Venue** | Physical/logical site where announcements occur; binds to a domain. | `venueId`, `tenantId`, `name`, `domainType`, `timezone`, `defaultLanguage`, `status` | `address`, `supportedLanguages`, `domainConfigId` | Belongs to `Tenant`; uses `DomainConfiguration`; has many `Announcement` | Tenant Admin; Active → Inactive | Mutable; Public/Internal | **Day 1** |
| **DomainConfiguration** | Defines allowed categories, required/optional `domainAttributes`, and validation rules per domain. | `domainConfigId`, `domainType`, `version`, `allowedCategories`, `attributeSchema` | `tenantId` (override), `defaultTtlHours` | Referenced by `Venue` | Platform/Tenant Admin; Active → Deprecated | Versioned/Immutable once active; Internal | **Day 1** |
| **OperatorMembership** | Maps a Cognito user (`userId`/`sub`) to a `Tenant` and optional `Venue`s with a role (`VIEWER`, `OPERATOR`, `VERIFIER`, `ADMIN`). | `membershipId`, `tenantId`, `userId`, `role`, `status`, `createdAt` | `venueIds` (empty = all venues in tenant), `invitedBy`, `updatedAt` | Belongs to `Tenant`; references Cognito `sub` | Tenant Admin; Invited → Active → Revoked | Mutable role/status; **Restricted operator info** | **Day 1** |
| **Announcement** | Logical announcement container representing a single operational situation/topic. | `announcementId`, `tenantId`, `venueId`, `domainType`, `currentVersionNumber`, `status`, `createdAt`, `createdBy` | `subjectReference`, `latestDraftVersion`, `updatedAt` | Belongs to `Venue`; has many `AnnouncementVersion`; has 0..1 `CurrentPublication` | Venue Operator; Draft → Active → Expired/Withdrawn | Mutable pointers/status; Public/Internal | **Day 1** |
| **AnnouncementVersion** | Immutable snapshot of announcement content, structured attributes, and verification state. | `announcementId`, `versionNumber`, `tenantId`, `venueId`, `title`, `body`, `category`, `priority`, `language`, `verificationStatus`, `createdAt`, `createdBy` | `domainAttributes`, `sourceAudioS3Uri`, `verifiedBy`, `verifiedAt`, `rejectionReason`, `supersedesVersion`, `expiresAt` | Belongs to `Announcement`; has many `Translation` | Operator/Verifier; Draft → PendingVerification → Verified/Rejected → Superseded | **Immutable content** once verified/published; Public (if published) / Internal | **Day 1** |
| **CurrentPublication** | Fast-read projection of the single authoritative published version of an `Announcement` for public feeds. | `announcementId`, `tenantId`, `venueId`, `publishedVersionNumber`, `title`, `body`, `category`, `priority`, `publishedAt`, `expiresAt` | `domainAttributes`, `subjectReference`, `availableLanguages` | 1:1 with published `Announcement`; mirrors `AnnouncementVersion` | System (atomic with verification/publication); Published → Superseded/Expired/Withdrawn | Replaced atomically on supersession; **Public** | **Day 1** |
| **ReconciliationRecord** | Tracks AI or operator matching between an incoming message and an existing `Announcement` (new vs. update vs. conflict). | `reconciliationId`, `tenantId`, `venueId`, `incomingSourceId`, `matchOutcome` (`NEW`, `UPDATE`, `AMBIGUOUS`, `CONFLICT`), `status`, `createdAt` | `candidateAnnouncementIds`, `selectedAnnouncementId`, `confidenceScore`, `resolvedBy`, `resolvedAt` | Belongs to `Venue`; links to `Announcement` | System/Verifier; Pending → Resolved/Dismissed | Mutable until resolved; Internal operational | **Day 2** (schema reserved Day 1) |
| **IdempotencyRecord** | Prevents duplicate creation/updates from retried API requests or duplicate webhook/AI events. | `idempotencyKey`, `tenantId`, `operationType`, `requestHash`, `responseStatus`, `createdAt`, `expiresAt` | `resourceId` | Scoped to `Tenant` | System; Created → Expired (TTL) | **Immutable**; Internal operational | **Day 1** |
| **AuditEvent** | Append-only record of all state-changing actions for accountability and compliance. | `auditId`, `tenantId`, `venueId`, `entityType`, `entityId`, `action`, `actorId`, `timestamp` | `beforeState`, `afterState`, `correlationId`, `reason` | Scoped to `Tenant`/`Venue` | System; Append-only | **Strictly Immutable**; Restricted/Internal | **Day 1** |
| **Translation** | Stores localized text (and optional TTS audio S3 URI) for a specific `AnnouncementVersion` and language. | `announcementId`, `versionNumber`, `languageCode`, `tenantId`, `venueId`, `translatedTitle`, `translatedBody`, `status`, `createdAt` | `ttsAudioS3Uri`, `provider`, `verifiedBy` | Belongs to `AnnouncementVersion` | System/Translator; Pending → Ready → Failed | Immutable per version+language; **Public** | **Day 2** |
| **ProcessingJob** | Tracks asynchronous AI jobs (transcription, extraction, translation) and their S3/result references. | `jobId`, `tenantId`, `venueId`, `jobType`, `status` (`QUEUED`, `RUNNING`, `SUCCEEDED`, `FAILED`), `createdAt` | `inputS3Uri`, `outputRef`, `errorMessage`, `retryCount`, `updatedAt` | Belongs to `Venue`; may reference `Announcement` | System; Queued → Running → Succeeded/Failed | Mutable status; Internal operational | **Day 2** |

### 6.2 Embedded Value Object

| Value Object | Purpose & Responsibilities | Required Attributes | Optional Attributes | Justification for Embedding |
| :--- | :--- | :--- | :--- | :--- |
| **SubjectReference** | Identifies the real-world subject and specific occurrence (e.g., Train 12951 on 2026-12-17, or `GENERAL`). | `subjectType` (e.g., `TRAIN`, `FLIGHT`, `CLINIC`, `COURSE`, `EVENT`, `GENERAL`), `occurrenceKey` | `subjectIdentifier`, `displayLabel` | Never queried independently of its `Announcement` or `CurrentPublication`; embedding avoids extra joins/reads. |

---

## 7. Entity Relationships

```mermaid
erDiagram
    Tenant ||--o{ Venue : owns
    Tenant ||--o{ OperatorMembership : grants
    DomainConfiguration ||--o{ Venue : configures
    Venue ||--o{ Announcement : hosts
    Announcement ||--o{ AnnouncementVersion : contains
    Announcement ||--o| CurrentPublication : publishes
    AnnouncementVersion ||--o{ Translation : localizes
    Venue ||--o{ ReconciliationRecord : tracks
    Venue ||--o{ ProcessingJob : runs
    Tenant ||--o{ AuditEvent : records
    Tenant ||--o{ IdempotencyRecord : enforces
```

---

## 8. Functional Requirements

| ID | Requirement | Priority | Acceptance Criteria |
| :--- | :--- | :--- | :--- |
| **DB-FR-001** | **Multi-tenancy:** All operational data must be isolated by `tenantId`. | Must Have (Day 1) | Queries for any operational entity require `tenantId`; cross-tenant reads return 0 items. |
| **DB-FR-002** | **Venue isolation:** Announcements, publications, and jobs must be scoped to a `venueId` within a `tenantId`. | Must Have (Day 1) | Venue-level queries return only items matching both `tenantId` and `venueId`. |
| **DB-FR-003** | **Operator membership:** Store operator-to-tenant/venue role assignments keyed to Cognito `userId` (`sub`). | Must Have (Day 1) | Authorization checks can resolve a user's active role for a given `tenantId` and `venueId`. |
| **DB-FR-004** | **Draft announcements:** Support creating and editing unverified draft announcement versions. | Must Have (Day 1) | Drafts are saved with `verificationStatus = DRAFT` and are excluded from `CurrentPublication`. |
| **DB-FR-005** | **Structured content:** Store universal attributes plus a `domainAttributes` map per version. | Must Have (Day 1) | Domain-specific fields (e.g., `platform`, `gate`, `room`) persist without schema changes. |
| **DB-FR-006** | **Verification:** Record human verification (`verifiedBy`, `verifiedAt`) or rejection (`rejectionReason`). | Must Have (Day 1) | Only `VERIFIER`/`ADMIN` actions transition a version to `VERIFIED` or `REJECTED`. |
| **DB-FR-007** | **Publication:** Publish a verified version to `CurrentPublication`. | Must Have (Day 1) | Public feed reads `CurrentPublication` and never exposes `DRAFT` or `REJECTED` versions. |
| **DB-FR-008** | **Announcement history:** Retain all `AnnouncementVersion` records for an `Announcement`. | Must Have (Day 1) | Querying by `announcementId` returns all versions in version order. |
| **DB-FR-009** | **Version management:** Assign monotonically increasing `versionNumber` per `Announcement`. | Must Have (Day 1) | Each new version increments `currentVersionNumber` atomically. |
| **DB-FR-010** | **Current published state:** Maintain at most one `CurrentPublication` per `Announcement`. | Must Have (Day 1) | Public feed returns exactly one active version per published announcement. |
| **DB-FR-011** | **Corrections:** Support creating a new version to correct a previously published version. | Must Have (Day 1) | Corrected version references `supersedesVersion` and preserves the prior version. |
| **DB-FR-012** | **Supersession:** Atomically replace `CurrentPublication` when a newer verified version is published. | Must Have (Day 1) | Old version is marked `SUPERSEDED` and `CurrentPublication` points to the new version in one transaction. |
| **DB-FR-013** | **Conflict tracking:** Persist `ReconciliationRecord` when incoming messages are ambiguous or conflict with verified data. | Should Have (Day 2) | Ambiguous/conflicting updates are queued for human review without overwriting `CurrentPublication`. |
| **DB-FR-014** | **Concurrent updates:** Detect concurrent modifications using optimistic locking (version/condition checks). | Must Have (Day 1) | Conflicting concurrent writes fail with a conflict error rather than silently overwriting. |
| **DB-FR-015** | **Idempotency:** Store `IdempotencyRecord` keyed by `tenantId` + `idempotencyKey`. | Must Have (Day 1) | Retried requests with the same key and payload return the original result without duplicate writes. |
| **DB-FR-016** | **Expiration:** Store `expiresAt` on `AnnouncementVersion` and `CurrentPublication`. | Must Have (Day 1) | Expired announcements are excluded from active public feeds even before background cleanup runs. |
| **DB-FR-017** | **Public feed:** Query active `CurrentPublication` items by `venueId` ordered by priority/recency. | Must Have (Day 1) | Public feed returns only `PUBLISHED`, non-expired items for the requested venue. |
| **DB-FR-018** | **Audit history:** Append an `AuditEvent` for every create, verify, reject, publish, supersede, and withdraw action. | Must Have (Day 1) | Every state transition has a corresponding immutable `AuditEvent`. |
| **DB-FR-019** | **Translation records:** Store `Translation` items keyed by `announcementId`, `versionNumber`, and `languageCode`. | Should Have (Day 2) | Translations for v1 do not leak into v2; each version has its own translations. |
| **DB-FR-020** | **Pagination:** Support cursor-based pagination for public feeds, version history, and audit logs. | Must Have (Day 1) | List queries accept a page limit and opaque cursor token and return a next-page token. |
| **DB-FR-021** | **Future processing jobs:** Store `ProcessingJob` status and S3/result references for async AI pipelines. | Should Have (Day 2) | Async transcription/extraction/translation jobs can be tracked from `QUEUED` to `SUCCEEDED`/`FAILED`. |

---

## 9. Non-Functional Requirements

*(Note: All numeric targets below are **proposed design targets**, not measured results.)*

| ID | Category | Requirement | Proposed Target |
| :--- | :--- | :--- | :--- |
| **DB-NFR-001** | **Security** | Encrypt all data at rest (AWS-managed or KMS) and in transit (TLS 1.2+). Never store credentials in DynamoDB. | 100% encrypted; 0 credentials in DB |
| **DB-NFR-002** | **Privacy** | Prohibit storing patient PII or unnecessary personal data in announcement content or audit payloads. | 0 PII fields in announcement schema |
| **DB-NFR-003** | **Consistency** | Use strong consistency / DynamoDB transactions for verification, publication, supersession, and idempotency. | Atomic state transitions (all-or-nothing) |
| **DB-NFR-004** | **Reliability** | Design for DynamoDB's multi-AZ durability and handle transient throttling with exponential backoff. | 99.99% availability target |
| **DB-NFR-005** | **Scalability** | Partition data by `tenantId` / `venueId` to avoid hot partitions during high-traffic venue events. | Linear scaling across venues |
| **DB-NFR-006** | **Performance** | Public feed reads should use single-query access without table scans. | Target < 50 ms DynamoDB read latency |
| **DB-NFR-007** | **Cost Efficiency** | Use on-demand capacity for hackathon/MVP; keep item sizes small by offloading audio to S3. | Item size < 400 KB (target < 16 KB) |
| **DB-NFR-008** | **Maintainability** | Keep persistence models decoupled from domain/API DTOs inside feature packages. | Clean modular monolith boundaries |
| **DB-NFR-009** | **Testability** | Support unit testing of business rules without live AWS dependencies. | 100% domain rule testability |
| **DB-NFR-010** | **Recoverability** | Enable Point-in-Time Recovery (PITR) on production DynamoDB tables. | PITR enabled for production |
| **DB-NFR-011** | **Auditability** | Audit events must be append-only and never updated or deleted by application code. | 0 update/delete operations on `AuditEvent` |
| **DB-NFR-012** | **Extensibility** | Support new domains via `DomainConfiguration` without altering core table schemas. | 0 schema changes for new domains |

---

## 10. Business Rules and Data Invariants

| ID | Rule / Invariant |
| :--- | :--- |
| **DB-BR-001** | **Tenant & Venue Ownership:** Every `Venue` belongs to exactly one `Tenant`; every `Announcement` belongs to exactly one `Venue` and its parent `Tenant`. |
| **DB-BR-002** | **Operator Authorization:** Only users with an `ACTIVE` `OperatorMembership` for the target `tenantId` (and `venueId`, if restricted) may perform operator/verifier actions. |
| **DB-BR-003** | **Valid States:** `AnnouncementVersion` must follow valid `verificationStatus` and `publicationStatus` transitions (see Section 11). |
| **DB-BR-004** | **Immutable Historical Content:** Once an `AnnouncementVersion` is `VERIFIED`, `PUBLISHED`, or `SUPERSEDED`, its content (`title`, `body`, `domainAttributes`, `subjectReference`) must never be mutated. Corrections require a new version. |
| **DB-BR-005** | **One Authoritative Publication:** An `Announcement` may have **at most one** active `CurrentPublication` at any point in time. |
| **DB-BR-006** | **Atomic Supersession:** Publishing a new version of an already-published `Announcement` must atomically mark the prior version `SUPERSEDED` and update `CurrentPublication`. |
| **DB-BR-007** | **Duplicate Prevention:** Duplicate submissions with the same `idempotencyKey` within a `Tenant` must not create duplicate announcements or versions. |
| **DB-BR-008** | **Concurrent Modification Detection:** Updates to `Announcement` or `CurrentPublication` must use conditional writes (`expectedVersion`) to prevent lost updates. |
| **DB-BR-009** | **Idempotency Key Reuse:** Reusing an `idempotencyKey` with a *different* `requestHash` must be rejected as a conflict (`409`). |
| **DB-BR-010** | **Out-of-Order Announcements:** Newer incoming messages must **never** automatically overwrite an already `VERIFIED` or `PUBLISHED` announcement; they must create a new draft/reconciliation candidate for human verification. |
| **DB-BR-011** | **Ambiguous Reconciliation:** When an incoming message matches multiple candidates or has low confidence, a `ReconciliationRecord` (`AMBIGUOUS`) must be created for human resolution. |
| **DB-BR-012** | **Announcement Expiration:** An announcement with `expiresAt <= now` must not be served as active in the public feed, regardless of whether DynamoDB TTL has deleted the item yet. |
| **DB-BR-013** | **Version-Specific Translations:** Every `Translation` is bound to a specific `(announcementId, versionNumber, languageCode)` and must never be served for a different version. |
| **DB-BR-014** | **Audit History:** Every state-changing operation must emit an `AuditEvent` containing actor, timestamp, entity, and action. |
| **DB-BR-015** | **Sensitive Data Protection:** Credentials, tokens, and patient PII must never be persisted in `Announcement`, `AnnouncementVersion`, `CurrentPublication`, or `AuditEvent`. |

---

## 11. Announcement Lifecycle

JanSignal separates **Verification State** (is the content accurate?) from **Publication State** (is it live on the public feed?).

```mermaid
stateDiagram-v2
    [*] --> DRAFT : Create Draft
    DRAFT --> PENDING_VERIFICATION : Submit
    PENDING_VERIFICATION --> VERIFIED : Human Verifies
    PENDING_VERIFICATION --> REJECTED : Human Rejects
    REJECTED --> DRAFT : Revise as New Draft
    VERIFIED --> PUBLISHED : Publish
    PUBLISHED --> SUPERSEDED : New Verified Version Published
    PUBLISHED --> EXPIRED : expiresAt Reached
    PUBLISHED --> WITHDRAWN : Operator Withdraws
```

### Unresolved Lifecycle Decisions (To Finalize in Later Milestones)
1. **Auto-publish on verify:** Should `VERIFIED` automatically transition to `PUBLISHED` in one step for MVP, or remain two distinct actions?
2. **Scheduled future publication:** Will `effectiveFrom > now` be supported in Day 1, or only immediate publication?
3. **Graceful withdrawal:** Should `WITHDRAWN` items remain briefly visible with a "Cancelled/Withdrawn" badge, or disappear immediately from `CurrentPublication`?

---

## 12. Privacy and Retention Requirements

### 12.1 Data Classification

| Classification | Examples | Storage & Access Rules |
| :--- | :--- | :--- |
| **Public Announcement Content** | `CurrentPublication`, published `AnnouncementVersion` text, `Translation` | Readable by public feed endpoints; no PII allowed. |
| **Internal Operational Information** | `Tenant`, `Venue`, `DomainConfiguration`, `DRAFT` versions, `ReconciliationRecord`, `ProcessingJob`, `IdempotencyRecord` | Restricted to authenticated operators/services within the `Tenant`. |
| **Restricted Operator Information** | `OperatorMembership` (Cognito `userId`, roles, venue assignments), `AuditEvent` (actor IDs) | Restricted to `ADMIN` / security audit; never exposed on public endpoints. |
| **Sensitive Security Information** | Passwords, MFA secrets, JWT signing keys, API secrets | **Never stored in DynamoDB.** Managed by Cognito / AWS Secrets Manager. |

### 12.2 Retention & Why DynamoDB TTL Is Not Enough

- **IdempotencyRecord:** Retain for **24–72 hours** via DynamoDB TTL.
- **CurrentPublication:** Active while published; remove/archive upon withdrawal or expiration.
- **AnnouncementVersion & AuditEvent:** Retain for operational/compliance window (e.g., **30–90 days** for hackathon/MVP, configurable per tenant tier in production)—never propose permanent retention without a compliance justification.
- **Translation:** Tied to `AnnouncementVersion` retention.
- **Why DynamoDB TTL cannot be the sole expiration mechanism:** DynamoDB TTL deletes expired items asynchronously (typically within **48 hours**, not at the exact second of `expiresAt`). Therefore, application queries **must always filter `expiresAt > now`** when serving public feeds (`DB-BR-012`).

---

## 13. MVP Scope (4-Day Hackathon)

| Milestone | Scope |
| :--- | :--- |
| **Day 1 (Mandatory)** | `Tenant`, `Venue`, `DomainConfiguration`, `OperatorMembership`, `Announcement`, `AnnouncementVersion`, `CurrentPublication`, `IdempotencyRecord`, `AuditEvent` (core state transitions, optimistic locking, public feed). |
| **Day 2 (AI & Translation)** | `ProcessingJob` (transcription/extraction/translation), `ReconciliationRecord` (AI conflict/update matching), `Translation` (multilingual feed). |
| **Day 3 (Deployment)** | DynamoDB table provisioning (IaC/CDK or console), PITR, IAM least-privilege roles, Cognito issuer wiring, S3 bucket for audio. |
| **Optional Future** | Tenant-level custom `DomainConfiguration` overrides, analytics/reporting exports, multi-region global tables. |

---

## 14. Assumptions

1. Amazon Cognito is the sole identity provider; `userId` corresponds to the Cognito `sub` claim.
2. Audio binaries and synthesized TTS files are stored in Amazon S3, with only S3 URIs stored in DynamoDB.
3. Single-region deployment is sufficient for the 4-day hackathon MVP.

---

## 15. Risks and Limitations

- **Hot Partitions:** A major venue (e.g., large airport or festival) could generate high read traffic on `CurrentPublication`. Mitigation: design partition keys and caching carefully in Step 4.2.
- **400 KB Item Limit:** Embedding large `domainAttributes` or `Translation` maps inside `AnnouncementVersion` could hit DynamoDB's 400 KB limit. Mitigation: `Translation` is a standalone entity, and audio lives in S3.
- **TTL Lag:** Relying on DynamoDB TTL alone would serve expired announcements. Mitigation: enforce `expiresAt > now` in query/filter logic.

---

## 16. Acceptance Criteria for Step 4.1

- [x] Existing repository inspected without modifying Java code or `pom.xml`.
- [x] Clear separation of DynamoDB vs. S3 vs. Cognito responsibilities.
- [x] All 13 conceptual entities documented with purpose, attributes, relationships, lifecycle, mutability, sensitivity, and priority.
- [x] All 6 domains analyzed with realistic examples and subject vs. occurrence identity.
- [x] Numbered `DB-FR-*`, `DB-NFR-*`, and `DB-BR-*` requirements defined.
- [x] Lifecycle, data classification, retention, TTL limitation, and MVP scope documented.

---

## 17. Decisions Requiring Further Analysis (Step 4.2+)

1. **Single-Table vs. Multi-Table Design:** Decide whether to use a single DynamoDB table or a small set of purpose-built tables (e.g., `Announcements`, `AuditEvents`, `Idempotency`) for clarity and hackathon speed.
2. **GSI Design:** Define Global Secondary Indexes for public feed queries (`venueId` + `publishedAt`/`priority`), operator membership lookup (`userId`), and reconciliation queues.
3. **Auto-Publish vs. Two-Step Publish:** Finalize whether `VERIFIED` immediately publishes.

---

## 18. Inputs for Step 4.2 (Access Patterns & Table Design)

Step 4.2 will take this requirements document as input to:
1. Enumerate all concrete read/write **access patterns** (e.g., *Get public feed for venue*, *List versions for announcement*, *Check idempotency key*, *Resolve operator memberships by Cognito `sub`*).
2. Choose **Single-Table vs. Multi-Table** strategy.
3. Design **Partition Keys (PK)**, **Sort Keys (SK)**, and **GSIs**.
4. Define **DynamoDB TransactWriteItems** patterns for atomic verification, publication, and supersession.
