# JanSignal — Universal DynamoDB Secondary Index & Alternative Access Path Design (Step 4.5)

**Document Status:** Draft for Milestone 4, Step 4.5  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Table:** `jansignal-{env}-core`  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

This document finalizes the **minimum reliable set of Global Secondary Indexes (GSIs)** and alternative access paths for JanSignal's single-table DynamoDB architecture (`jansignal-{env}-core`).

By using **sparse-index membership** and **key-prefix overloading**, **2 physical GSIs (`GSI1` and `GSI2`)** cleanly satisfy all remaining access patterns from Step 4.2 (`AP-013`, `AP-020`, `AP-021`, `AP-023`, `AP-032`, `AP-034`, `AP-038`, and reverse `OperatorMembership` lookup) while keeping storage, write amplification, and hackathon complexity minimal.

---

## 2. Repository Inspection

- **Steps 4.1–4.4 Verified:** `01-database-requirements.md` (21 `DB-FR`, 12 `DB-NFR`, 15 `DB-BR`), `02-access-patterns.md` (38 `AP-001`–`AP-038`), `03-database-architecture.md` (1 table `jansignal-{env}-core`), and `04-key-design.md` (`PK`/`SK` templates + `PublicVenueLookup`).
- **Codebase Status:** Java 21, Spring Boot `4.2.0`, `SecurityConfig.java`, `pom.xml`, and `FoundationIntegrationTests.java` remain untouched.

---

## 3. Previous Architecture Verification

- **Confirmed:** 29 access patterns are directly supported by base-table `PK`/`SK` operations (`GetItem`, `Query`, `TransactWriteItems`).
- **Confirmed:** `PublicVenueLookup` (`PK = PUBVENUE#<qrOrSlug>`, `SK = META`) handles `AP-007` with guaranteed uniqueness, removing the need for a QR GSI.

---

## 4. Unresolved Access Pattern Analysis

The following patterns require secondary access paths:
1. **`AP-032` (Public Venue Feed):** Very high frequency; anonymous; query active `CurrentPublication`s for `(tenantId, venueId)` ordered by priority/recency.
2. **`AP-013` (Pending Verification Queue):** Medium frequency; `VERIFIER+`; query `AnnouncementVersion`s with `verificationStatus = PENDING_VERIFICATION` for `(tenantId, venueId)`.
3. **`AP-020` & `AP-021` (Subject/Occurrence & Duplicate Matching):** Medium frequency; internal reconciliation service; query active announcements by `(tenantId, venueId, subjectType, subjectIdentifier, occurrenceKey)`.
4. **`AP-023` (Conflict Review Queue):** Low frequency; `VERIFIER+`; query `ReconciliationRecord`s with `status = PENDING` for `(tenantId, venueId)`.
5. **`AP-034` (Tenant/Venue Audit History):** Low frequency; `ADMIN`; query `AuditEvent`s across a `venueId` (not just a single `announcementId`).
6. **`AP-038` (Failed Processing Jobs):** Low frequency; `OPERATOR+`; query `ProcessingJob`s with `status = FAILED` for `(tenantId, venueId)`.
7. **Reverse Operator Membership:** Auth/UI; list all `Tenant`s for a Cognito `issuer` + `sub`.

---

## 5. Secondary Access Path Alternatives

- **Global Secondary Indexes (GSIs):** Selected. Supports cross-partition queries (`venueId` feed, queues, subject matching, reverse user lookup) on `jansignal-{env}-core`.
- **Local Secondary Indexes (LSIs):** Not applicable for cross-announcement queries (LSIs share the base `PK` and cannot exceed 10 GB per partition).
- **Dedicated Lookup Records:** Already used for `PublicVenueLookup` (`AP-007`) where strict uniqueness is required.

---

## 6. Selected GSI Architecture

**2 Physical GSIs** using sparse-index membership (an item only appears in the GSI if its `GSI1PK`/`GSI2PK` attributes are present):
- **`GSI1` (`GSI1PK`, `GSI1SK`):** Venue-scoped feeds and work queues (`AP-032`, `AP-013`, `AP-023`, `AP-034`, `AP-038`).
- **`GSI2` (`GSI2PK`, `GSI2SK`):** Subject/occurrence matching (`AP-020`, `AP-021`) and reverse operator membership lookup.

---

## 7. Complete Physical GSI Catalog

| Index | PK Attribute | SK Attribute | Indexed Entities | Projection | Supported APs | Priority |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| **GSI1** | `GSI1PK` (S) | `GSI1SK` (S) | `CurrentPublication`, `AnnouncementVersion` (pending), `ReconciliationRecord` (pending), `AuditEvent`, `ProcessingJob` (failed) | `INCLUDE` (public/queue summary fields) | `AP-032`, `AP-013`, `AP-023`, `AP-034`, `AP-038` | P0 (`AP-032`, `AP-013`, `AP-034`), P1 (`AP-023`, `AP-038`) |
| **GSI2** | `GSI2PK` (S) | `GSI2SK` (S) | `CurrentPublication` / `Announcement`, `OperatorMembership` | `INCLUDE` (`announcementId`, `category`, `subjectReference`, `role`, `status`) | `AP-020`, `AP-021`, Reverse `OperatorMembership` | P0 (Membership), P1 (`AP-020`, `AP-021`) |

---

## 8. Sparse-Index Design

Items only enter `GSI1` or `GSI2` when they belong to an active queue or feed:
- **`AnnouncementVersion`:** `GSI1PK` is set **only** when `verificationStatus = PENDING_VERIFICATION`. Upon `VERIFIED` or `REJECTED`, `GSI1PK`/`GSI1SK` are **removed** (`REMOVE GSI1PK, GSI1SK`).
- **`CurrentPublication`:** `GSI1PK` and `GSI2PK` are present while published; deleted when `CurrentPublication` is removed on withdrawal/expiration.
- **`ReconciliationRecord`:** `GSI1PK` is present **only** while `status = PENDING`; removed when `RESOLVED`.
- **`ProcessingJob`:** `GSI1PK` is present **only** when `status = FAILED`; removed on retry/resolution.

---

## 9. Operator Work Queues (`GSI1`)

- **Pending Verification (`AP-013`):** `GSI1PK = VERIFYQ#<tenantId>#<venueId>`, `GSI1SK = <createdAt>#<announcementId>#<v>`.
- **Conflict Queue (`AP-023`):** `GSI1PK = CONFLICTQ#<tenantId>#<venueId>`, `GSI1SK = <createdAt>#<reconId>`.
- **Failed Jobs (`AP-038`):** `GSI1PK = JOBFAILQ#<tenantId>#<venueId>`, `GSI1SK = <createdAt>#<jobId>`.
- **Safety Rule:** A GSI queue result **never** authorizes verification or publication on its own; the service must read/verify against the base table (`TransactWriteItems` with conditional checks).

---

## 10. Universal Subject Matching (`GSI2`)

- **Key Template (`AP-020`, `AP-021`):**
  - `GSI2PK = SUBJ#<tenantId>#<venueId>#<subjectType>#<subjectIdOrGeneral>#<occurrenceKey>`
  - `GSI2SK = <category>#<announcementId>`
- **Six-Domain Examples:**
  - Railways: `SUBJ#wr-rail#mmct#TRAIN#12951#2026-12-17`
  - Airports: `SUBJ#igia#t3#FLIGHT#AI-402#2026-12-17`
  - Hospitals: `SUBJ#apollo#delhi#CLINIC#ORTHO-OPD#2026-12-17-AM`
  - Universities: `SUBJ#iitd#main#COURSE#CS-301#2026-12-17T10:00`
  - Weddings: `SUBJ#sharma#garden#EVENT#SANGEET#2026-12-17`
  - Festivals: `SUBJ#nh7#pune#STAGE#MAIN#2026-12-17-NIGHT`
  - General: `SUBJ#wr-rail#mmct#GENERAL#NONE#2026-12-17`

---

## 11. Subject Uniqueness and GSI Consistency Safeguards

- **Concurrency Scenario:** Operator A publishes; `TransactWriteItems` succeeds, but `GSI2` has eventual consistency lag. Operator B queries `GSI2`, gets 0 results, and tries to publish conflicting info.
- **Safeguard:** Never treat a `GSI2` query returning 0 results as proof of nonexistence. If strict `(subject, occurrence, category)` uniqueness is required for a domain, use a conditional base-table reservation/lock item (`PK = TENANT#<tenantId>#VENUE#<venueId>#SUBJLOCK#<subjectHash>`, `SK = <category>`) in `TransactWriteItems` (`attribute_not_exists(PK)`). General announcements (`GENERAL`) do not use subject locks.

---

## 12. Public Feed Architecture (`GSI1`)

- **Selected Approach:** **GSI-based public feed query on `CurrentPublication`** (`AP-032`).
- **Key Template:** `GSI1PK = PUBFEED#<tenantId>#<venueId>`, `GSI1SK = <priorityRank>#<invertedOrIsoPublishedAt>#<announcementId>`.
- **Why:** `CurrentPublication` already contains only public-safe attributes. No extra projection record is needed, and `TransactWriteItems` updates `CurrentPublication` atomically on publication/supersession/withdrawal.

---

## 13. Public Feed Consistency and Ordering

- **Priority Rank:** `1` (`CRITICAL`), `2` (`HIGH`), `3` (`NORMAL`), `4` (`LOW`), followed by `publishedAt` and `announcementId` tie-breaker.
- **Expiration Filtering:** `Query` on `GSI1` includes `FilterExpression: expiresAt > :now` so expired items are never returned even before TTL cleanup.

---

## 14. Operator Membership Queries (`GSI2`)

- **Base Table (`AP-008`, `AP-009`):** Strongly consistent `GetItem` on `PK = TENANT#<tenantId>`, `SK = OP#<issuer>#<sub>`.
- **Reverse Lookup (`GSI2`):** `GSI2PK = USER#<issuer>#<sub>`, `GSI2SK = TENANT#<tenantId>` lists all tenants for a logged-in user. Critical authorization checks still use the strongly consistent base-table `GetItem`.

---

## 15. Background Access Paths

- `AP-036` (Create/Update Job) and `AP-037` (Get Job Status) use base-table `PK`/`SK`.
- `AP-038` (Failed Jobs) uses `GSI1` (`JOBFAILQ#<tenantId>#<venueId>`).

---

## 16. Index Projection Decisions

Both `GSI1` and `GSI2` use **`INCLUDE`** projections (projecting only the minimal attributes needed for feed cards, queue rows, and candidate matching) rather than `ALL` (which duplicates large `body` or `domainAttributes` unnecessarily) or `KEYS_ONLY` (which would require N+1 `GetItem` calls for every feed/queue item).

---

## 17. Index Lifecycle Transitions

- **Draft Created (`AP-010`):** No GSI keys.
- **Submitted (`PENDING_VERIFICATION`):** Add `GSI1PK = VERIFYQ#...`.
- **Verified (`AP-014`) / Rejected (`AP-015`):** Remove `GSI1PK`/`GSI1SK` from `AnnouncementVersion`.
- **Published (`AP-017`) / Superseded (`AP-025`):** `CurrentPublication` has `GSI1PK = PUBFEED#...` and `GSI2PK = SUBJ#...`.
- **Withdrawn (`AP-031`) / Expired (`AP-030`):** `CurrentPublication` is deleted, automatically removing it from `GSI1` and `GSI2`.

---

## 18. Conceptual Query Examples

- **Public Venue Feed (`AP-032`):**
  - `TableName`: `jansignal-{env}-core`, `IndexName`: `GSI1`
  - `KeyConditionExpression`: `GSI1PK = :pk` (`PUBFEED#wr-rail#mmct`)
  - `FilterExpression`: `expiresAt > :now`
  - `Limit`: `20`, `ExclusiveStartKey`: decoded opaque cursor.

---

## 19. Pagination Strategy

Use `LastEvaluatedKey` / `ExclusiveStartKey` wrapped in an opaque, base64-encoded API cursor bound to `(tenantId, venueId, queryType)`. Bounded page sizes (default 20, max 50).

---

## 20. Security and Privacy

- Public feed (`GSI1` on `CurrentPublication`) projects **only** public-safe fields (`title`, `body`, `category`, `priority`, `publishedAt`, `expiresAt`, `subjectReference`, `availableLanguages`).
- No `createdBy`, `verifiedBy`, `AuditEvent`, or patient PII ever enters `GSI1` or `GSI2`.

---

## 21. Hot Partition Risks

- High-traffic venues (e.g., major festivals or airports) concentrate `AP-032` reads on `PUBFEED#<tenantId>#<venueId>`.
- **Mitigation:** Bounded page sizes (20 items), small `INCLUDE` projections, and optional short-lived HTTP/CDN caching in Day 3.

---

## 22. Cost Considerations

- **2 GSIs** instead of 5+ minimizes write amplification and storage duplication.
- Sparse indexing ensures `DRAFT`, `VERIFIED`, `SUPERSEDED`, and `RESOLVED` items consume zero GSI storage.

---

## 23. Architecture Amendments

- **Idempotency Scoping Flag (for Step 4.8):** `PK = TENANT#<tenantId>#IDEM#<op>` should be reviewed in Step 4.8 to confirm whether `venueId` or caller `sub` should be included in the scope.
- **Subject Uniqueness Lock:** Optional conditional `SUBJLOCK` item documented for strict `(subject, occurrence, category)` uniqueness.

---

## 24. Complete 38-Pattern Coverage Matrix

- **Base Table `PK`/`SK` (31 patterns):** `AP-001`–`AP-012`, `AP-014`–`AP-019`, `AP-022`, `AP-024`–`AP-031`, `AP-033`, `AP-035`–`AP-037`.
- **GSI1 (5 patterns):** `AP-013`, `AP-023`, `AP-032`, `AP-034`, `AP-038`.
- **GSI2 (2 patterns + Reverse Membership):** `AP-020`, `AP-021`, plus reverse `OperatorMembership` lookup.
- **Total:** **38 / 38 (100% covered)**.

---

## 25. MVP and Deferred Scope

- **Day 1 (P0):** `GSI1` (`AP-032`, `AP-013`, `AP-034`) and `GSI2` (Reverse `OperatorMembership`).
- **Day 2 (P1):** `GSI1` (`AP-023`, `AP-038`) and `GSI2` (`AP-020`, `AP-021`).

---

## 26. Acceptance Criteria for Step 4.5

- [x] Minimum physical GSIs (`GSI1`, `GSI2`) finalized with exact key templates, sparse rules, and `INCLUDE` projections.
- [x] All 38 access patterns (`AP-001`–`AP-038`) covered.
- [x] No Java files, `pom.xml`, or AWS resources created or modified.

---

## 27. Inputs for Step 4.6 (Authorization, Isolation & Security Enforcement)

Step 4.6 will define:
- Java-layer `OperatorMembership` enforcement using Cognito `issuer` + `sub`.
- Cross-tenant and cross-venue IDOR prevention.
- Public endpoint data-minimization enforcement.

---

## References (Official AWS DynamoDB Documentation)
- Amazon DynamoDB Global Secondary Indexes & Sparse Indexes: AWS DynamoDB Developer Guide
- Amazon DynamoDB Index Projections (`KEYS_ONLY`, `INCLUDE`, `ALL`): AWS DynamoDB Developer Guide
