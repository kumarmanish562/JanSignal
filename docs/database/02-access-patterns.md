# JanSignal — Universal DynamoDB Access Pattern Design (Step 4.2)

**Document Status:** Draft for Milestone 4, Step 4.2  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Database:** Amazon DynamoDB  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

This document defines the **38 universal DynamoDB access patterns (`AP-001` through `AP-038`)** required by JanSignal across all six target domains (**Railways, Airports, Hospitals, Universities, Weddings, Festivals**) and future configurable domains.

Per Step 4.2 boundaries, this document **does not** finalize physical table names, partition keys (PK), sort keys (SK), or Global Secondary Indexes (GSIs)—those belong to Step 4.3. Instead, it establishes:
- Every read and write operation, its initiating actor, consistency requirement, pagination, and authorization boundary.
- Atomic transaction boundaries (`TransactWriteItems`) for verification, publication, supersession, and idempotency.
- Why public feeds, reconciliation, and idempotency require distinct access patterns and consistency guarantees.

---

## 2. Existing Repository Inspection

Inspection of `M:\SpringBoot\Project\JanSignal` confirms:
- **Step 4.1 Complete:** [01-database-requirements.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/01-database-requirements.md) defines 12 standalone entities, 1 embedded value object (`SubjectReference`), 21 `DB-FR-*`, 12 `DB-NFR-*`, and 15 `DB-BR-*`.
- **Backend Foundation:** Java 21, Spring Boot `4.2.0`, feature-based modular monolith (`com.nobitech.jansignal`), fail-closed `SecurityConfig` (Cognito JWT planned), `ProblemDetail` exception handling, and `FoundationIntegrationTests`.
- **Git Status:** `backend/ARCHITECTURE.md` modified (reference to Step 4.1); `docs/database/01-database-requirements.md` untracked; no Java or `pom.xml` changes.

---

## 3. Inputs from Step 4.1

- **Multi-Tenancy & Venue Isolation (`DB-FR-001`, `DB-FR-002`):** Every operational access pattern is scoped to `tenantId` (and `venueId` where applicable).
- **Immutable History & Single Authoritative Publication (`DB-BR-004`, `DB-BR-005`, `DB-BR-006`):** `AnnouncementVersion` content is immutable once verified/published; `CurrentPublication` holds at most one active published version per `Announcement`.
- **Human-in-the-Loop Safety (`DB-BR-010`):** Newer messages never auto-overwrite verified announcements.
- **Expiration (`DB-BR-012`):** Public feed queries must filter `expiresAt > now` at read time; DynamoDB TTL is only background cleanup.

---

## 4. Access Pattern Actors

| Actor | Responsibilities | Data Access Boundaries | Authorization Requirements |
| :--- | :--- | :--- | :--- |
| **Public User** | Views public venue feeds, announcement details, and translations via QR/web. | Read-only access to `CurrentPublication`, `Translation` (for published versions), and public `Venue` metadata. | Anonymous; no access to drafts, rejected items, `AuditEvent`, or `OperatorMembership`. |
| **Venue Operator** | Creates/edits drafts, submits for verification, withdraws announcements. | Read/write `Announcement`, `AnnouncementVersion` (`DRAFT`), `ReconciliationRecord` within assigned `tenantId`/`venueId`. | Cognito JWT + `ACTIVE` `OperatorMembership` (`OPERATOR`, `VERIFIER`, or `ADMIN`). |
| **Authorized Verifier** | Verifies/rejects pending versions, approves/resolves reconciliation conflicts, publishes. | Read/write `AnnouncementVersion`, `CurrentPublication`, `ReconciliationRecord`, `AuditEvent`. | Cognito JWT + `ACTIVE` `OperatorMembership` (`VERIFIER` or `ADMIN`). |
| **Tenant Administrator** | Manages `Tenant`, `Venue`, `DomainConfiguration`, `OperatorMembership`, views `AuditEvent`. | Full tenant-scoped administrative access. | Cognito JWT + `ACTIVE` `OperatorMembership` (`ADMIN`). |
| **Publication Service** | Executes atomic publication, supersession, and withdrawal transitions. | Transactional writes across `Announcement`, `AnnouncementVersion`, `CurrentPublication`, `AuditEvent`. | Internal Java service enforcing `VERIFIER`/`ADMIN` checks. |
| **Reconciliation Service** | Matches incoming messages against active announcements by subject/occurrence. | Reads `CurrentPublication` / `Announcement` candidates; writes `ReconciliationRecord`. | Internal Java service scoped to `tenantId`/`venueId`. |
| **Audit Service** | Appends immutable `AuditEvent` records on every state change. | Append-only writes to `AuditEvent`; read-only queries for `ADMIN`. | Internal Java service; no update/delete allowed. |
| **Background Processing Worker** | Polls/updates `ProcessingJob`, invokes AI pipelines. | Read/write `ProcessingJob` within `tenantId`/`venueId`. | Internal service / IAM role. |
| **Transcription Service** | Updates `ProcessingJob` with speech-to-text output and S3 audio URI. | Write `ProcessingJob` output; create `DRAFT` `AnnouncementVersion`. | Internal service. |
| **Translation Service** | Writes version-specific `Translation` records. | Write `Translation` keyed by `(announcementId, versionNumber, languageCode)`. | Internal service. |
| **Maintenance Process** | Cleans up expired `CurrentPublication` projections if needed beyond TTL. | Conditional delete/archive of expired `CurrentPublication`. | Internal scheduled job. |

---

## 5. Universal Access Pattern Catalog

*(All 38 patterns are domain-agnostic. **P0** = Day 1 MVP, **P1** = Day 2 AI/Translation, **P2** = Day 3/Future.)*

| ID | Name | Actor | R/W | Inputs | Scope | Output | Filter / Sort / Page | Consistency | Freq | Priority | Candidate Op | Auth & Errors |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **AP-001** | Create Tenant | Tenant Admin | W | `tenantId`, `name`, `status` | Tenant | Created `Tenant` | N/A | Conditional (`attribute_not_exists`) | Low | P0 | `PutItem` | Admin; `409` if exists |
| **AP-002** | Get Tenant | Tenant Admin / Service | R | `tenantId` | Tenant | `Tenant` | N/A | Strong | Med | P0 | `GetItem` | Member; `404` if missing |
| **AP-003** | Create Venue | Tenant Admin | W | `tenantId`, `venueId`, `domainType`, `name` | Tenant | Created `Venue` | N/A | Conditional (`attribute_not_exists`) | Low | P0 | `PutItem` | `ADMIN`; `409` if exists |
| **AP-004** | Get Venue | Public / Operator | R | `tenantId`, `venueId` | Tenant+Venue | `Venue` | N/A | Eventual (Public) / Strong (Admin) | High | P0 | `GetItem` | Public metadata only for anon |
| **AP-005** | List Tenant Venues | Tenant Admin / Operator | R | `tenantId`, `cursor` | Tenant | List of `Venue` | Optional `status`; Sort by `name`; Paginated | Eventual | Med | P0 | `Query` | Member; empty list if none |
| **AP-006** | Get/Update DomainConfiguration | Tenant Admin / Service | R/W | `domainConfigId` (or `domainType`) | Global/Tenant | `DomainConfiguration` | N/A | Strong | Med | P0 | `GetItem` / `PutItem` | `ADMIN` for write; `404` if missing |
| **AP-007** | Resolve Public QR Identifier | Public User | R | `qrCodeId` (or `publicSlug`) | Public | `tenantId`, `venueId`, `Venue` | Active venues only | Eventual | Very High | P0 | `Query` (GSI) | Anonymous; `404` if inactive |
| **AP-008** | Get Operator Membership | Auth / Service | R | `tenantId`, `userId` (Cognito `sub`) | Tenant | `OperatorMembership` | `status = ACTIVE` | **Strong** | High | P0 | `GetItem` | Authenticated; `403` if not active |
| **AP-009** | Check Venue-Level Permission | Auth / Service | R | `tenantId`, `userId`, `venueId` | Tenant+Venue | Boolean / Role | `venueIds` empty or contains `venueId` | **Strong** | High | P0 | `GetItem` (via AP-008) | Authenticated; `403` if denied |
| **AP-010** | Create Announcement Draft | Venue Operator | W | `tenantId`, `venueId`, `announcementId`, draft payload | Tenant+Venue | `Announcement` + `AnnouncementVersion` (v1) + `AuditEvent` | N/A | Transactional | Med | P0 | `TransactWriteItems` | `OPERATOR+`; `409` on duplicate |
| **AP-011** | Get Announcement | Operator / Verifier | R | `tenantId`, `venueId`, `announcementId` | Tenant+Venue | `Announcement` | N/A | **Strong** | High | P0 | `GetItem` | `OPERATOR+`; `404` if missing |
| **AP-012** | Update Draft Version | Venue Operator | W | `tenantId`, `venueId`, `announcementId`, `versionNumber`, `expectedRevision` | Tenant+Venue | Updated `DRAFT` `AnnouncementVersion` | Only when `verificationStatus = DRAFT` | Conditional (`expectedRevision`) | Med | P0 | `UpdateItem` | `OPERATOR+`; `409` on stale/non-draft |
| **AP-013** | Query Pending Verification | Authorized Verifier | R | `tenantId`, `venueId`, `cursor` | Tenant+Venue | List of `AnnouncementVersion` | `verificationStatus = PENDING_VERIFICATION`; Sort by `createdAt`; Paginated | Eventual (verify with Strong read before action) | Med | P0 | `Query` (GSI) | `VERIFIER+` |
| **AP-014** | Verify Announcement Version | Authorized Verifier | W | `tenantId`, `venueId`, `announcementId`, `versionNumber`, `verifiedBy` | Tenant+Venue | Updated `AnnouncementVersion` (`VERIFIED`) + `AuditEvent` | Must be `PENDING_VERIFICATION` | Transactional + Conditional | Med | P0 | `TransactWriteItems` | `VERIFIER+`; `409` on invalid state |
| **AP-015** | Reject Announcement Version | Authorized Verifier | W | `tenantId`, `venueId`, `announcementId`, `versionNumber`, `rejectionReason` | Tenant+Venue | Updated `AnnouncementVersion` (`REJECTED`) + `AuditEvent` | Must be `PENDING_VERIFICATION` | Transactional + Conditional | Low | P0 | `TransactWriteItems` | `VERIFIER+`; `409` on invalid state |
| **AP-016** | Get Current Publication | Public / Service | R | `tenantId`, `venueId`, `announcementId` | Tenant+Venue | `CurrentPublication` | `expiresAt > now` | Eventual (Public) / **Strong** (Reconciliation) | Very High | P0 | `GetItem` | Public if active; `404` if expired/withdrawn |
| **AP-017** | Publish Verified Version | Publication Service | W | `tenantId`, `venueId`, `announcementId`, `versionNumber` | Tenant+Venue | `AnnouncementVersion` (`PUBLISHED`) + `CurrentPublication` + `AuditEvent` | Must be `VERIFIED` | **Transactional** | Med | P0 | `TransactWriteItems` | `VERIFIER+`; `409` if not `VERIFIED` |
| **AP-018** | Get Announcement Version | Operator / Verifier | R | `tenantId`, `venueId`, `announcementId`, `versionNumber` | Tenant+Venue | `AnnouncementVersion` | N/A | Strong | Med | P0 | `GetItem` | `OPERATOR+`; `404` if missing |
| **AP-019** | List Announcement History | Operator / Verifier | R | `tenantId`, `venueId`, `announcementId`, `cursor` | Tenant+Venue | Ordered list of `AnnouncementVersion` | Sort by `versionNumber` DESC; Paginated | Strong | Med | P0 | `Query` | `OPERATOR+` |
| **AP-020** | Match by Subject & Occurrence | Reconciliation Service | R | `tenantId`, `venueId`, `subjectType`, `subjectIdentifier`, `occurrenceKey` | Tenant+Venue | Candidate `Announcement` / `CurrentPublication` | Active/non-expired | Eventual (GSI) + Strong `GetItem` confirm | Med | P1 | `Query` (GSI) + `GetItem` | Internal Service |
| **AP-021** | Detect Semantic/Content Duplicate | Reconciliation Service | R | `tenantId`, `venueId`, `category`, `occurrenceKey` | Tenant+Venue | Candidate `CurrentPublication` list | Active items in time window | Eventual | Med | P1 | `Query` | Internal Service |
| **AP-022** | Record Conflict / Reconciliation | Reconciliation Service | W | `tenantId`, `venueId`, `reconciliationId`, `matchOutcome`, candidates | Tenant+Venue | `ReconciliationRecord` + `AuditEvent` | N/A | Transactional | Med | P1 | `TransactWriteItems` | Internal Service |
| **AP-023** | Query Conflict Review Queue | Authorized Verifier | R | `tenantId`, `venueId`, `cursor` | Tenant+Venue | Pending `ReconciliationRecord` list | `status = PENDING`; Sort by `createdAt`; Paginated | Eventual | Low | P1 | `Query` (GSI) | `VERIFIER+` |
| **AP-024** | Resolve Reconciliation Decision | Authorized Verifier | W | `tenantId`, `venueId`, `reconciliationId`, `selectedAnnouncementId` | Tenant+Venue | Updated `ReconciliationRecord` + `AuditEvent` | Must be `PENDING` | Transactional + Conditional | Low | P1 | `TransactWriteItems` | `VERIFIER+`; `409` if already resolved |
| **AP-025** | Atomic Supersession | Publication Service | W | `tenantId`, `venueId`, `announcementId`, `newVersion`, `oldVersion` | Tenant+Venue | Old `AnnouncementVersion` (`SUPERSEDED`) + New (`PUBLISHED`) + `CurrentPublication` + `Announcement` + `AuditEvent` | Old must be `PUBLISHED`, New must be `VERIFIED` | **Transactional** | Med | P0 | `TransactWriteItems` | `VERIFIER+`; `409` on state mismatch |
| **AP-026** | Stale Update Detection | All Write Services | W | `expectedVersion` / `expectedRevision` | Tenant+Venue | Success or `409 Conflict` | Condition expression | **Conditional** | High | P0 | `UpdateItem` / `TransactWriteItems` | `ConditionalCheckFailedException` → `409` |
| **AP-027** | Get Idempotency Record | API / Service | R | `tenantId`, `idempotencyKey` | Tenant | `IdempotencyRecord` | `expiresAt > now` | **Strong** | High | P0 | `GetItem` | Authenticated; `404` if new |
| **AP-028** | Reserve Idempotency Key | API / Service | W | `tenantId`, `idempotencyKey`, `requestHash`, `expiresAt` | Tenant | Reserved `IdempotencyRecord` (`IN_PROGRESS`) | `attribute_not_exists` | **Conditional** | High | P0 | `PutItem` | `409` if key exists with diff hash |
| **AP-029** | Complete Idempotent Operation | API / Service | W | `tenantId`, `idempotencyKey`, `responseStatus`, `resourceId` | Tenant | Updated `IdempotencyRecord` (`COMPLETED`) | `status = IN_PROGRESS` | Conditional / Transactional | High | P0 | `UpdateItem` / `TransactWriteItems` | Internal |
| **AP-030** | Expire Announcement | Maintenance / Service | W | `tenantId`, `venueId`, `announcementId` | Tenant+Venue | `AnnouncementVersion` (`EXPIRED`) + delete `CurrentPublication` + `AuditEvent` | `expiresAt <= now` | Transactional + Conditional | Low | P0 | `TransactWriteItems` | Internal / Maintenance |
| **AP-031** | Withdraw Announcement | Operator / Verifier | W | `tenantId`, `venueId`, `announcementId`, `reason` | Tenant+Venue | `AnnouncementVersion` (`WITHDRAWN`) + delete `CurrentPublication` + `AuditEvent` | Currently `PUBLISHED` | **Transactional** | Low | P0 | `TransactWriteItems` | `OPERATOR+`; `409` if not published |
| **AP-032** | Query Public Venue Feed | Public User | R | `tenantId`, `venueId`, `cursor` | Tenant+Venue | Active `CurrentPublication` list | `expiresAt > now`; Sort by `priority` / `publishedAt` DESC; Paginated | Eventual | **Very High** | P0 | `Query` | Anonymous; no PII/audit/internal fields |
| **AP-033** | Get Public Announcement Details | Public User | R | `tenantId`, `venueId`, `announcementId` | Tenant+Venue | `CurrentPublication` (public fields only) | `expiresAt > now` | Eventual | High | P0 | `GetItem` | Anonymous; `404` if expired/missing |
| **AP-034** | Query Audit History | Tenant Admin | R | `tenantId`, `venueId` (opt), `cursor` | Tenant/Venue | `AuditEvent` list | Sort by `timestamp` DESC; Paginated | Eventual | Low | P0 | `Query` | `ADMIN` only |
| **AP-035** | Get Version-Specific Translation | Public / Service | R | `tenantId`, `venueId`, `announcementId`, `versionNumber`, `languageCode` | Tenant+Venue | `Translation` | `status = READY` | Eventual | High | P1 | `GetItem` | Public if version is published |
| **AP-036** | Create/Update Processing Job | Background Worker | W | `tenantId`, `venueId`, `jobId`, `jobType`, `status` | Tenant+Venue | `ProcessingJob` | N/A | Conditional | Med | P1 | `PutItem` / `UpdateItem` | Internal Worker |
| **AP-037** | Get Processing Job Status | Operator / Worker | R | `tenantId`, `venueId`, `jobId` | Tenant+Venue | `ProcessingJob` (incl. transcription/extraction refs) | N/A | Strong | Med | P1 | `GetItem` | `OPERATOR+` / Worker |
| **AP-038** | Query Failed Processing Jobs | Operator / Worker | R | `tenantId`, `venueId`, `cursor` | Tenant+Venue | Failed `ProcessingJob` list | `status = FAILED`; Sort by `createdAt` DESC; Paginated | Eventual | Low | P1 | `Query` (GSI) | `OPERATOR+` / Worker |

---

## 6. Requirements Traceability Matrix

- **Multi-tenancy & Venue Isolation (`DB-FR-001`, `DB-FR-002`):** `AP-001`–`AP-038` (all scoped to `tenantId` / `venueId`).
- **Operator Membership (`DB-FR-003`):** `AP-008`, `AP-009`.
- **Drafts, Verification, Publication (`DB-FR-004`–`DB-FR-007`):** `AP-010`, `AP-012`, `AP-013`, `AP-014`, `AP-015`, `AP-017`.
- **History, Versioning, Supersession (`DB-FR-008`–`DB-FR-012`):** `AP-018`, `AP-019`, `AP-025`.
- **Conflict Tracking & Concurrent Updates (`DB-FR-013`, `DB-FR-014`):** `AP-020`–`AP-024`, `AP-026`.
- **Idempotency (`DB-FR-015`):** `AP-027`, `AP-028`, `AP-029`.
- **Expiration, Withdrawal, Public Feed (`DB-FR-016`, `DB-FR-017`):** `AP-007`, `AP-016`, `AP-030`, `AP-031`, `AP-032`, `AP-033`.
- **Audit, Translations, Pagination, Jobs (`DB-FR-018`–`DB-FR-021`):** `AP-034`, `AP-035`, `AP-036`, `AP-037`, `AP-038`.

---

## 7. Six-Domain Workflow Analysis

Every domain follows the exact same core access patterns:
1. **Create Draft (`AP-010`):** Operator/AI creates `Announcement` + `AnnouncementVersion` (v1) + `AuditEvent`.
2. **Verify & Publish (`AP-014`, `AP-017`):** Verifier approves v1 → `CurrentPublication` is created atomically.
3. **Public Feed (`AP-032`):** Public users scan QR (`AP-007`) and read `CurrentPublication`.
4. **Correction & Reconciliation (`AP-020`, `AP-022`, `AP-024`):** Incoming update matches `SubjectReference` (`subjectType` + `subjectIdentifier` + `occurrenceKey`) or flags `AMBIGUOUS`.
5. **Atomic Supersession (`AP-025`):** Verifier approves v2 → v1 becomes `SUPERSEDED`, v2 becomes `PUBLISHED`, `CurrentPublication` updates atomically.
6. **History (`AP-019`):** Operators inspect v1 and v2 in order.

**Domain Examples:**
- **Railways:** `TRAIN:12951` / `2026-12-17` (Platform 2 → Platform 4).
- **Airports:** `FLIGHT:AI-402` / `2026-12-17` (Gate B08 → Gate B12).
- **Hospitals:** `CLINIC:ORTHO-OPD` / `2026-12-17-AM` (20-min delay, Block C Room 204 — zero patient PII).
- **Universities:** `COURSE:CS-301` / `2026-12-17T10:00` (Hall A → Lecture Theatre 3).
- **Weddings:** `EVENT:SANGEET` / `2026-12-17` (7:30 PM Garden Pavilion).
- **Festivals:** `STAGE:MAIN` / `2026-12-17-NIGHT` (Rescheduled to 9:00 PM).
- **General Announcements:** `GENERAL` / `2026-12-17` (e.g., *"Water fountains near Gate 3 out of service"*) — matched via `AP-021` + operator review rather than service ID.

---

## 8. Read Operation Analysis

- **`GetItem`:** Exact single-item lookups (`AP-002`, `AP-004`, `AP-008`, `AP-011`, `AP-016`, `AP-018`, `AP-027`, `AP-033`, `AP-035`, `AP-037`). Lowest latency, supports strong consistency.
- **`Query`:** Collection retrieval with sorting and pagination (`AP-005`, `AP-007`, `AP-013`, `AP-019`, `AP-020`, `AP-021`, `AP-023`, `AP-032`, `AP-034`, `AP-038`). Avoids full-table scans.
- **`BatchGetItem` / `TransactGetItems`:** Reserved for future multi-item hydration if needed; not required for Day 1 MVP.

---

## 9. Write Operation Analysis

- **Simple/Conditional `PutItem` & `UpdateItem`:** `AP-001`, `AP-003`, `AP-012`, `AP-028`, `AP-036`. Use `attribute_not_exists` or `expectedRevision` to prevent overwrites.
- **`TransactWriteItems` (Multi-Item Atomic):** Required whenever multiple records must succeed or fail together (`AP-010`, `AP-014`, `AP-015`, `AP-017`, `AP-022`, `AP-024`, `AP-025`, `AP-030`, `AP-031`).

---

## 10. Transaction Boundaries

Per AWS DynamoDB documentation, `TransactWriteItems` supports up to **100 actions** and **4 MB** per atomic all-or-nothing transaction, and cannot target the same item twice in one transaction.

```mermaid
flowchart LR
    A["Verify & Publish (AP-017)"] --> T1["TransactWriteItems"]
    T1 --> U1["Update AnnouncementVersion (PUBLISHED)"]
    T1 --> P1["Put/Replace CurrentPublication"]
    T1 --> A1["Put AuditEvent"]

    B["Atomic Supersession (AP-025)"] --> T2["TransactWriteItems"]
    T2 --> U2["Update Old Version (SUPERSEDED)"]
    T2 --> U3["Update New Version (PUBLISHED)"]
    T2 --> P2["Update CurrentPublication"]
    T2 --> A2["Put AuditEvent"]
```

---

## 11. Consistency Requirements

- **Strongly Consistent Reads Required:** `AP-008` (Operator Membership), `AP-009` (Permission Check), `AP-011` (Announcement), `AP-016` (CurrentPublication during Reconciliation), `AP-018`/`AP-019` (Versions), `AP-027` (Idempotency).
- **Eventually Consistent Reads Acceptable:** `AP-032` (Public Venue Feed), `AP-033` (Public Details), `AP-007` (QR Resolution), `AP-013` (Pending Queue), `AP-023` (Conflict Queue).
- **Why GSI + Strong Read + Conditional Write Are All Needed:** DynamoDB Global Secondary Indexes (GSIs) **only support eventually consistent reads**. A dashboard query (`AP-013`) may show stale state; therefore, before executing `AP-014` (Verify) or `AP-025` (Supersede), the service must perform a strongly consistent `GetItem` and/or enforce a **conditional expression** (`expectedRevision`, `verificationStatus = PENDING_VERIFICATION`) inside `TransactWriteItems` to prevent race conditions.

---

## 12. Public Feed Requirements

- **Dedicated Public Read Projection (`CurrentPublication`):** Isolates public reads from internal drafts, rejected versions, audit logs, and operator identities.
- **Anonymous Access:** `AP-007`, `AP-032`, `AP-033`, `AP-035` require no Cognito JWT.
- **Strict Filtering:** Queries must exclude `expiresAt <= now`, `WITHDRAWN`, and `SUPERSEDED` items.
- **Data Minimization:** Never return `createdBy`, `verifiedBy`, `AuditEvent`, or restricted `domainAttributes`.

---

## 13. Reconciliation Access Patterns

- **Candidate Retrieval (`AP-020`, `AP-021`):** Fetches active `CurrentPublication` / `Announcement` items matching `(tenantId, venueId, subjectType, subjectIdentifier, occurrenceKey)` or `(category, occurrenceKey)`.
- **Java Engine Decides, Repository Persists:** The repository returns candidates; the Java reconciliation engine determines `NEW`, `UPDATE`, `AMBIGUOUS`, or `CONFLICT`.
- **No Auto-Overwrite:** Contradictory or out-of-order messages create a `ReconciliationRecord` (`AP-022`) for human resolution (`AP-024`).

---

## 14. Idempotency Access Patterns

- **Workflow:** `AP-027` (Check) → `AP-028` (Reserve with `IN_PROGRESS` + `requestHash`) → Execute Operation → `AP-029` (Mark `COMPLETED`).
- **Key Reuse with Different Payload:** Rejected with `409 Conflict` (`DB-BR-009`).
- **Request Idempotency vs. Semantic Duplicate Detection:** Idempotency prevents duplicate *API retries* (same `idempotencyKey`); semantic duplicate detection (`AP-021`) prevents duplicate *announcements* from different sources.
- **Operations Requiring Idempotency:** Draft creation (`AP-010`), verification (`AP-014`), publication (`AP-017`), supersession (`AP-025`), withdrawal (`AP-031`). Read operations do not require idempotency.

---

## 15. Pagination and Ordering

- **DynamoDB Cursor Model:** `LastEvaluatedKey` returned by `Query` is passed as `ExclusiveStartKey` on the next request.
- **Opaque API Tokens:** API responses must wrap `LastEvaluatedKey` in an encrypted/signed or opaque base64 token bound to `(tenantId, venueId, queryType)` so clients cannot tamper with keys or cross-tenant boundaries.
- **Deterministic Ordering:** Equal timestamps must be broken by a deterministic tie-breaker (e.g., `announcementId` or `versionNumber`).
- **Filter Expression Caveat:** DynamoDB applies `FilterExpression` *after* reading items, so a page may return fewer items than `Limit` even when `LastEvaluatedKey` is non-null.

---

## 16. Security and Privacy Analysis

- **Application-Layer Authorization:** DynamoDB key design alone is **not** sufficient for authorization. Java services must validate Cognito JWT `sub` against `OperatorMembership` (`AP-008`, `AP-009`) before any write or internal read.
- **IDOR Prevention:** Every `GetItem`/`Query` must include `tenantId` (and `venueId`) derived from the authenticated context or validated public QR/slug, never trusting unvalidated client-supplied tenant IDs.
- **Zero Credentials & Zero Patient PII:** Passwords/secrets live in Cognito; hospital announcements reference only public operational units.

---

## 17. Workload Assumptions

*(Hypothetical MVP assumptions—not measured results.)*
- **Very High Frequency:** `AP-007` (QR resolution), `AP-032` (Public Venue Feed).
- **High Frequency:** `AP-004`, `AP-008`, `AP-009`, `AP-016`, `AP-027`–`AP-029`, `AP-033`, `AP-035`.
- **Medium Frequency:** `AP-010`, `AP-012`–`AP-014`, `AP-017`–`AP-022`, `AP-025`, `AP-036`, `AP-037`.
- **Low Frequency:** `AP-001`, `AP-003`, `AP-015`, `AP-023`, `AP-024`, `AP-030`, `AP-031`, `AP-034`, `AP-038`.

---

## 18. Scalability and Cost Considerations

- **Hot Partitions:** A major festival or airport could concentrate reads on one `venueId`. Mitigation: keep `CurrentPublication` items small (< 16 KB) and consider short-lived HTTP/CDN caching for `AP-032` in Day 3.
- **Unbounded History:** `AnnouncementVersion` and `AuditEvent` grow over time; enforce cursor pagination (`AP-019`, `AP-034`) and retention/TTL policies.
- **On-Demand Capacity:** Recommended for hackathon MVP to avoid capacity planning overhead.

---

## 19. MVP Prioritization

- **Day 1 (P0 — Mandatory):** `AP-001`–`AP-019`, `AP-025`–`AP-034`.
- **Day 2 (P1 — AI & Translation):** `AP-020`–`AP-024`, `AP-035`–`AP-038`.
- **Day 3+ (P2 — Deployment & Scale):** CDN/caching for public feeds, IaC provisioning.

---

## 20. Risks and Unresolved Decisions

1. **Single-Table vs. Multi-Table:** To be finalized in Step 4.3 (small multi-table vs. single-table).
2. **Public Feed Sorting:** Sort by `priority` then `publishedAt` DESC, or `publishedAt` DESC with pinned `CRITICAL` items?
3. **Auto-Publish on Verify:** Whether `AP-014` and `AP-017` are combined into one UI action for Day 1 MVP.

---

## 21. Acceptance Criteria for Step 4.2

- [x] All 38 access patterns (`AP-001`–`AP-038`) documented with all 20 required attributes.
- [x] Traceability to Step 4.1 requirements established.
- [x] All six domains + general announcements validated against the same core patterns.
- [x] Read, write, transaction, consistency, public feed, reconciliation, idempotency, pagination, and security analyzed.
- [x] No Java files, `pom.xml`, or physical table/key schemas modified or finalized.

---

## 22. Inputs for Step 4.3 (Table, Key & GSI Design)

Step 4.3 will use this catalog to:
1. Decide **Single-Table vs. Multi-Table** layout.
2. Define exact **Partition Keys (PK)** and **Sort Keys (SK)** for each entity.
3. Define **GSIs** for `AP-007` (QR resolution), `AP-013` (Pending verification), `AP-020` (Subject/occurrence matching), `AP-023` (Conflict queue), and `AP-038` (Failed jobs).

---

## References (Official AWS DynamoDB Documentation)
- Amazon DynamoDB `TransactWriteItems` (100 items / 4 MB limit, atomicity): AWS DynamoDB API Reference
- Amazon DynamoDB Global Secondary Indexes (Eventual consistency): AWS DynamoDB Developer Guide
- Amazon DynamoDB Query Pagination (`LastEvaluatedKey` / `ExclusiveStartKey`): AWS DynamoDB Developer Guide
