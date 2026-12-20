# JanSignal — Universal DynamoDB Physical Database Architecture & Entity Design (Step 4.3)

**Document Status:** Draft for Milestone 4, Step 4.3  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Database:** Amazon DynamoDB  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

This document defines the **physical DynamoDB table architecture** and **logical entity organization** for JanSignal, building directly on Step 4.1 ([01-database-requirements.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/01-database-requirements.md)) and Step 4.2 ([02-access-patterns.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/02-access-patterns.md)).

**Key Architectural Selection:** A **Single-Table DynamoDB Architecture** (`jansignal-{env}-core`) for all operational, transactional, and public-read records, paired with **Amazon S3** for audio binaries and **Amazon Cognito** for authentication credentials.

Per Step 4.3 boundaries, exact Partition Key (`PK`), Sort Key (`SK`), and Global Secondary Index (`GSI`) key encodings are **deferred to Step 4.4**.

---

## 2. Existing Repository Inspection

- **Step 4.1 & 4.2 Verified:** `01-database-requirements.md` (13 entities, 21 `DB-FR`, 12 `DB-NFR`, 15 `DB-BR`) and `02-access-patterns.md` (38 access patterns `AP-001`–`AP-038`) are complete.
- **Backend Foundation:** Java 21, Spring Boot `4.2.0`, feature-based modular monolith (`com.nobitech.jansignal`), fail-closed `SecurityConfig`, `ProblemDetail` exception handling, and `FoundationIntegrationTests` remain intact with zero Java or `pom.xml` modifications.

---

## 3. Confirmed Requirements and Access Patterns

- **38 Access Patterns (`AP-001`–`AP-038`):** 18 reads (`GetItem`, `Query`) and 20 writes (conditional `PutItem`/`UpdateItem`, atomic `TransactWriteItems`).
- **Core Invariants:** Strict `tenantId` + `venueId` isolation, immutable `AnnouncementVersion` content, single authoritative `CurrentPublication` per `Announcement`, atomic supersession, and `expiresAt > now` filtering on public feeds.

---

## 4. Architecture Alternatives

We evaluated four physical DynamoDB architectures:
1. **Separate Physical Tables per Domain** (e.g., `RailwaysTable`, `AirportsTable`, `HospitalsTable`...): Violates universal product scope, duplicates repositories, and breaks extensible domain configuration. **Rejected.**
2. **Multi-Table by Logical Entity** (e.g., `Tenants`, `Venues`, `Announcements`, `Versions`, `CurrentPublications`, `AuditEvents`, `Idempotency`): Clearer per-entity IAM, but increases operational overhead (7–10 tables to provision, monitor, and configure for a 4-day hackathon) and loses item-collection co-location for `Announcement` + `AnnouncementVersion` + `CurrentPublication`.
3. **Single-Table DynamoDB Architecture** (1 physical table `jansignal-{env}-core`): Co-locates related records (e.g., `Announcement` + `AnnouncementVersion` + `CurrentPublication`), supports all `TransactWriteItems` boundaries, minimizes table provisioning/IAM boilerplate for a 4-day hackathon, and scales uniformly across all domains. **Selected.**
4. **Limited Hybrid Architecture** (e.g., Core Table + separate `AuditEvents` table): Useful at massive enterprise scale for independent cold-tier archival, but unnecessary operational complexity for MVP. Can be split later if audit volume warrants.

---

## 5. Architecture Comparison

| Criterion | Per-Domain Tables | Multi-Table (By Entity) | Single-Table (Selected) | Hybrid (Core + Audit) |
| :--- | :--- | :--- | :--- | :--- |
| **Universal Domain Support** | Poor (violates rule) | Good | **Excellent** | Excellent |
| **Tenant & Venue Isolation** | Good | Good | **Good (with app auth)** | Good |
| **Transaction Support (`TransactWriteItems`)** | Supported | Supported (DynamoDB transactions work across tables too) | **Supported (co-located)** | Supported |
| **Public Feed & Versioning** | Poor | Requires cross-table reads | **Single-table queries** | Single-table queries |
| **Hackathon Speed & Ops** | High overhead | Medium-High overhead | **Lowest overhead (1 table)** | Medium overhead |
| **Repository Complexity** | Very High | Low per table, many tables | **Moderate (cleanly scoped)** | Moderate |

*(Note: DynamoDB `TransactWriteItems` works across multiple tables as well as within a single table, and single-table is not automatically cheaper—the selection here is driven by co-located `Announcement` + `Version` + `CurrentPublication` access patterns and minimal 4-day hackathon provisioning overhead.)*

---

## 6. Selected Physical Architecture

- **Proposed Physical Tables:** **1** (`jansignal-{env}-core`, e.g., `jansignal-local-core`, `jansignal-dev-core`, `jansignal-prod-core`).
- **Records Stored:** `Tenant`, `Venue`, `DomainConfiguration`, `OperatorMembership`, `Announcement`, `AnnouncementVersion`, `CurrentPublication`, `ReconciliationRecord`, `IdempotencyRecord`, `AuditEvent`, `Translation`, `ProcessingJob`.
- **External Stores:** **Amazon S3** (raw audio & TTS audio), **Amazon Cognito** (credentials & JWTs).

```mermaid
flowchart TB
    App["Spring Boot Modular Monolith (com.nobitech.jansignal)"]
    App -->|"Auth (JWT / sub)"| Cognito["Amazon Cognito (Credentials & Identity)"]
    App -->|"Audio Binaries (URI ref)"| S3["Amazon S3 (Raw & TTS Audio)"]
    App -->|"All Structured Data & Transactions"| DDB["Amazon DynamoDB: jansignal-{env}-core (Single Table)"]
```

---

## 7. Universal Entity Catalog

Evaluation of all 16 candidate entities/records from Step 4.3:

| Candidate | Classification | Justification / Role | Priority |
| :--- | :--- | :--- | :--- |
| **Tenant** | Independent Persistence Record | Root multi-tenant isolation boundary (`AP-001`, `AP-002`). | P0 |
| **Venue** | Independent Persistence Record | Physical/logical site scoped to `Tenant` (`AP-003`–`AP-005`). | P0 |
| **DomainConfiguration** | Independent Persistence Record (or built-in Java + DB override) | Defines allowed categories & `domainAttributes` schema (`AP-006`). | P0 |
| **OperatorMembership** | Independent Persistence Record | Maps Cognito `sub` to `Tenant`/`Venue` role (`AP-008`, `AP-009`). | P0 |
| **Announcement** | Independent Persistence Record (Aggregate Root) | Stable identity, `currentVersionNumber`, `latestDraftVersion`, `SubjectReference` (`AP-010`, `AP-011`). | P0 |
| **AnnouncementVersion** | Independent Persistence Record | Immutable content snapshot + verification state (`AP-012`–`AP-015`, `AP-018`, `AP-019`). | P0 |
| **VerificationDecision** | **Embedded Value Object** (inside `AnnouncementVersion` + `AuditEvent`) | Always 1:1 with a version's verification/rejection; no independent query needed. | P0 |
| **CurrentPublication** | Independent Persistence Record (Authoritative + Public Projection) | Single authoritative published version per `Announcement`; serves `AP-016`, `AP-032`, `AP-033`. | P0 |
| **SubjectLookup** | **Lookup via GSI** on `Announcement` / `CurrentPublication` | Avoids duplicating full records; supports `AP-020`. | P1 |
| **PublicFeedItem** | **Merged into `CurrentPublication`** | `CurrentPublication` already contains only public-safe fields, avoiding extra write amplification. | P0 |
| **PublicVenueLookup** | **Lookup via GSI** on `Venue` (`qrCodeId` / `publicSlug`) | Resolves `AP-007` without a separate duplicated table/record. | P0 |
| **ReconciliationRecord** | Independent Persistence Record | Tracks `AMBIGUOUS`/`CONFLICT` matches for human review (`AP-022`–`AP-024`). | P1 |
| **IdempotencyRecord** | Independent Persistence Record (TTL-enabled) | Prevents duplicate API retries (`AP-027`–`AP-029`). | P0 |
| **AuditEvent** | Independent Persistence Record (Append-Only) | Immutable compliance trail (`AP-034`). | P0 |
| **Translation** | Independent Persistence Record | Version-specific localized text + TTS URI (`AP-035`). | P1 |
| **ProcessingJob** | Independent Persistence Record | Async AI job status & S3/result refs (`AP-036`–`AP-038`). | P1 |

---

## 8. Entity Relationships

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

## 9. Tenant and Venue Organization

- **Ownership:** `Tenant` owns `Venue`s and `OperatorMembership`s. `Venue` owns `timezone`, `defaultLanguage`, `supportedLanguages`, `domainType`, and `qrCodeId`/`publicSlug`.
- **Disabled Venues:** If `Venue.status != ACTIVE`, public QR resolution (`AP-007`) and public feed (`AP-032`) return `404` / empty, and operators cannot publish.
- **Authorization Boundary:** Database keys scope data by `tenantId` and `venueId`, but **Java application services must always validate Cognito `sub` against `OperatorMembership`** (`AP-008`, `AP-009`).

---

## 10. Announcement Aggregate Design

- **Aggregate Root:** `Announcement` holds `announcementId`, `tenantId`, `venueId`, `SubjectReference` (embedded), `latestCreatedVersion`, `latestVerifiedVersion`, and `currentlyPublishedVersion` (distinct pointers—never assumed identical!).
- **Why New Messages Don't Auto-Overwrite:** A new draft or AI-extracted message creates a new `AnnouncementVersion` (`DRAFT` / `PENDING_VERIFICATION`) or `ReconciliationRecord`, leaving `currentlyPublishedVersion` untouched until a human verifies and publishes it.
- **Immutable Content:** Once `AnnouncementVersion` is `VERIFIED`, `PUBLISHED`, or `SUPERSEDED`, its content fields are never modified.

---

## 11. Current Publication Design

- **`CurrentPublication`** is a dedicated 1:1 record per published `Announcement` (keyed so at most one can exist per `announcementId`).
- **Supports:** Fast public feed (`AP-032`), reconciliation candidate checks (`AP-016`, `AP-020`), expected-revision checks (`AP-026`), atomic supersession (`AP-025`), withdrawal (`AP-031`), and expiration (`AP-030`).
- **Invariant Enforcement:** `TransactWriteItems` atomically updates `AnnouncementVersion` + `CurrentPublication` + `Announcement` pointers + `AuditEvent`.

---

## 12. Public Feed Projection Design

- **Selected Strategy:** `CurrentPublication` serves directly as the **public-safe feed projection** (merging `PublicFeedItem` into `CurrentPublication`).
- **Why:** Eliminates extra write amplification while keeping public reads completely isolated from `DRAFT`, `REJECTED`, `AuditEvent`, and `OperatorMembership` records.
- **Allowed Attributes:** `announcementId`, `tenantId`, `venueId`, `publishedVersionNumber`, `title`, `body`, `category`, `priority`, `publishedAt`, `expiresAt`, `subjectReference`, `domainAttributes` (public-safe), `availableLanguages`.
- **Prohibited Attributes:** `createdBy`, `verifiedBy`, `rejectionReason`, `AuditEvent`, `OperatorMembership`, internal job IDs.

---

## 13. Mutable and Immutable Record Strategy

| Mutability Class | Records | Notes |
| :--- | :--- | :--- |
| **Mutable** | `Tenant`, `Venue`, `OperatorMembership`, `ProcessingJob` | Updated in place with conditional checks. |
| **Conditionally Mutable** | `Announcement` (pointers), `AnnouncementVersion` (only while `DRAFT`), `ReconciliationRecord` (until resolved) | Protected by `expectedRevision` / state preconditions. |
| **Immutable After Finalization** | `AnnouncementVersion` (content once `VERIFIED`/`PUBLISHED`/`SUPERSEDED`), `Translation` | Application-enforced immutability (DynamoDB itself does not enforce immutability without IAM/application rules). |
| **Append-Only** | `AuditEvent` | Never updated or deleted by application code. |
| **Derived & Replaceable** | `CurrentPublication` | Atomically replaced on supersession; deleted on withdrawal/expiration. |
| **Temporary (TTL)** | `IdempotencyRecord` | Expires via DynamoDB TTL (24–72h). |

---

## 14. Lookup Records and Data Duplication

- **Public Venue Lookup (`AP-007`):** GSI on `Venue` (`qrCodeId` / `publicSlug`) → avoids duplicating `Venue`.
- **Subject & Occurrence Lookup (`AP-020`):** GSI on `CurrentPublication` / `Announcement` (`tenantId`, `venueId`, `subjectType`, `subjectIdentifier`, `occurrenceKey`) → avoids separate `SubjectLookup` table.
- **Verification Queue (`AP-013`) & Conflict Queue (`AP-023`):** GSIs filtered by status (`PENDING_VERIFICATION`, `PENDING`).

---

## 15. Transaction Boundaries

All multi-record state transitions use `TransactWriteItems` (AWS limit: **100 items / 4 MB**):
1. **Draft Creation (`AP-010`):** `Announcement` + `AnnouncementVersion` (v1) + `AuditEvent`.
2. **Verification (`AP-014`) / Rejection (`AP-015`):** `AnnouncementVersion` + `AuditEvent`.
3. **Initial Publication (`AP-017`):** `AnnouncementVersion` (`PUBLISHED`) + `CurrentPublication` + `Announcement` + `AuditEvent`.
4. **Atomic Supersession (`AP-025`):** Old `AnnouncementVersion` (`SUPERSEDED`) + New `AnnouncementVersion` (`PUBLISHED`) + `CurrentPublication` + `Announcement` + `AuditEvent`.
5. **Withdrawal (`AP-031`) / Expiration (`AP-030`):** `AnnouncementVersion` + delete `CurrentPublication` + `AuditEvent`.
6. **Conflict Resolution (`AP-024`):** `ReconciliationRecord` + `AuditEvent`.

---

## 16. Storage and Retention

- **Item Size Limit:** DynamoDB max item size is **400 KB**. Keeping audio in **Amazon S3** and `Translation` as separate items keeps core items < 16 KB.
- **Business Expiration vs. TTL:** DynamoDB TTL deletes items asynchronously (up to ~48 hours). Public feed queries (`AP-032`, `AP-033`) **must** filter `expiresAt > now` at read time.
- **Historical Retention:** Superseded `AnnouncementVersion` and `AuditEvent` records are retained (e.g., 30–90 days for MVP) and never deleted solely because an announcement is superseded.

---

## 17. Environment Architecture

- **Naming Convention:** `jansignal-{env}-core` (`local`, `dev`, `prod`).
- **Local Development:** Configurable endpoint override (e.g., DynamoDB Local or AWS dev profile); **never** use personal AWS root credentials.
- **Automated Testing:** Unit tests mock repository interfaces; integration tests use isolated test prefixes/tables.
- **Cloud MVP:** Single AWS region, On-Demand capacity, Point-in-Time Recovery (PITR) enabled for production.

---

## 18. Security and Privacy

- **Zero Credentials in DB:** Cognito manages passwords/MFA/JWTs.
- **Zero Patient PII:** Hospital announcements reference only departments/wards/rooms.
- **Least-Privilege IAM:** Application IAM role scoped strictly to `jansignal-{env}-core` and its GSIs.

---

## 19. Access Pattern Coverage Matrix

All **38 access patterns (`AP-001`–`AP-038`)** from Step 4.2 are fully supported by the single-table architecture (`jansignal-{env}-core`) using `GetItem`, `Query` (base table + GSIs), conditional `PutItem`/`UpdateItem`, and `TransactWriteItems`. No access pattern is left unsupported.

---

## 20. Architecture Decision Records (ADRs)

- **DB-ADR-001 (Physical Table):** Single-table (`jansignal-{env}-core`) selected over multi-table for co-located `Announcement` + `Version` + `CurrentPublication` and minimal hackathon ops. *(Reconsider if audit volume requires separate cold-tier table.)*
- **DB-ADR-002 (Universal Domain Model):** Core attributes + validated `domainAttributes` map governed by `DomainConfiguration` (built-in Java config for MVP, DB overrides optional).
- **DB-ADR-003 (Public Feed Projection):** Merge `PublicFeedItem` into `CurrentPublication` to eliminate extra write amplification while preserving strict public-safe data isolation.
- **DB-ADR-004 (Immutable History):** `AnnouncementVersion` content is immutable once verified/published; corrections create a new version.
- **DB-ADR-005 (Atomic Supersession):** Use `TransactWriteItems` for `AP-017` and `AP-025` so partial publication is impossible.

---

## 21. MVP Implementation Scope

- **Day 1 (P0):** Single table `jansignal-{env}-core`, `Tenant`, `Venue`, `DomainConfiguration`, `OperatorMembership`, `Announcement`, `AnnouncementVersion`, `CurrentPublication`, `IdempotencyRecord`, `AuditEvent`.
- **Day 2 (P1):** `ReconciliationRecord`, `Translation`, `ProcessingJob`.

---

## 22. Deferred Features

- Custom tenant-level `DomainConfiguration` overrides, multi-region Global Tables, separate cold-tier `AuditEvent` archival table.

---

## 23. Risks and Unresolved Decisions

- **Hot Partitions:** High-traffic venues on `AP-032` (mitigated by small items and future Day 3 caching).
- **Unresolved for Step 4.4+:** Exact `PK`/`SK`/`GSI` key formats, and whether `VERIFIED` auto-publishes in one UI step.

---

## 24. Acceptance Criteria for Step 4.3

- [x] Architecture alternatives compared and single-table selected with justification.
- [x] All 16 candidate entities classified and 12 standalone + 1 embedded + GSI lookups defined.
- [x] All 38 access patterns from Step 4.2 mapped and supported.
- [x] No physical `PK`/`SK`/`GSI` key formats finalized; no Java/`pom.xml` changes.

---

## 25. Inputs for Step 4.4 (Partition Key, Sort Key & GSI Design)

Step 4.4 will design exact `PK`, `SK`, and `GSI` key structures for `jansignal-{env}-core` to support:
- Exact lookups (`Tenant`, `Venue`, `OperatorMembership`, `Announcement`, `AnnouncementVersion`, `CurrentPublication`, `IdempotencyRecord`, `Translation`, `ProcessingJob`).
- Collection queries (tenant venues, announcement version history, public venue feed, audit history).
- GSIs for `qrCodeId`/`publicSlug` (`AP-007`), pending verification (`AP-013`), subject/occurrence matching (`AP-020`), conflict queue (`AP-023`), and failed jobs (`AP-038`).

---

## References (Official AWS DynamoDB Documentation)
- Amazon DynamoDB Item Size Limit (400 KB) & `TransactWriteItems` (100 items / 4 MB): AWS DynamoDB Developer Guide
- Amazon DynamoDB Global Secondary Indexes (Eventual Consistency): AWS DynamoDB Developer Guide
