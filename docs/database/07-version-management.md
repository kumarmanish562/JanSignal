# JanSignal — Universal Announcement Version History, Lifecycle & Supersession Architecture (Step 4.7)

**Document Status:** Draft for Milestone 4, Step 4.7  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Table:** `jansignal-{env}-core`  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

This document defines the **announcement aggregate, version allocation, verification & publication state machines, supersession, withdrawal, expiration, `SUBJLOCK` lifecycle, and version-specific translation rules** for JanSignal, building on Steps 4.1–4.6.

---

## 2. Existing Repository Inspection & 3. Confirmed Architecture

- **Verified:** Single-table `jansignal-{env}-core`, string `PK`/`SK`, `GSI1` & `GSI2`, 12 standalone entities + `PublicVenueLookup` + `SUBJLOCK`, 38 access patterns (`AP-001`–`AP-038`), 6-digit zero-padded versions, UTC ISO-8601 millisecond timestamps, Cognito JWT + `OperatorMembership` authorization.
- **Codebase Status:** Zero Java or `pom.xml` changes.

---

## 4. Announcement Aggregate

- **Partition Key:** `TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>`
- **Co-located Records:** `META` (`Announcement`), `CURRENT` (`CurrentPublication`), `VERSION#<v>` (`AnnouncementVersion`), `AUDIT#<ts>#<eventId>` (`AuditEvent`), `TRANSLATION#<v>#<lang>` (`Translation`).
- **External Related Records:** `ReconciliationRecord` (`RECON#<reconId>`), `SUBJLOCK` (`SUBJLOCK#<subjectHash>`).

---

## 5. Version Concepts

| Concept | Persisted Where | Purpose |
| :--- | :--- | :--- |
| `latestCreatedVersion` | `Announcement` (`META`) | Highest allocated version number (e.g., `000003` for a new draft). |
| `latestVerifiedVersion` | `Announcement` (`META`) | Highest version number that passed human verification (`VERIFIED`). |
| `currentlyPublishedVersion` | `Announcement` (`META`) & `CurrentPublication` (`CURRENT`) | The single authoritative live version (e.g., `000002`), updated atomically. |
| `aggregateRevision` | `Announcement` (`META`) | Monotonic optimistic-lock counter for `META` updates. |
| `draftRevision` | `AnnouncementVersion` (`VERSION#<v>`) | Optimistic-lock counter while `verificationStatus == DRAFT`. |
| `publicationRevision` | `CurrentPublication` (`CURRENT`) | Optimistic-lock counter for supersession/withdrawal/expiration. |

*Example:* v1 is `SUPERSEDED`, v2 is `PUBLISHED` (`currentlyPublishedVersion = 2`, `latestVerifiedVersion = 2`), and v3 is a `DRAFT` (`latestCreatedVersion = 3`).

---

## 6. Version Allocation

- **Initial Allocation:** `000001` when `Announcement` is created (`AP-010`).
- **Subsequent Allocation:** Atomically increment `Announcement.latestCreatedVersion` using `aggregateRevision` optimistic lock (`000001`..`999999`).
- **Overflow:** Reject with `409 Conflict` if `999999` is reached (create a new `Announcement`).
- **Gaps:** Failed allocations do not advance `latestCreatedVersion`; gaps are avoided by atomic `TransactWriteItems`.

---

## 7. Draft Mutability & 8. Immutable Finalized Content

- **Mutable in `DRAFT`:** `title`, `body`, `category`, `priority`, `domainAttributes`, `expiresAt`, `subjectReference` (guarded by `draftRevision`).
- **Content Freezing:** Upon `PENDING_VERIFICATION`, `VERIFIED`, `PUBLISHED`, `SUPERSEDED`, `WITHDRAWN`, or `EXPIRED`, content is **strictly immutable**. Corrections or rejected-version revisions create a **new** `DRAFT` version.
- **Abandoned Drafts:** Retained for auditability (not deleted in MVP).

---

## 9. Verification State Machine

```mermaid
stateDiagram-v2
    [*] --> DRAFT : Draft Created
    DRAFT --> PENDING_VERIFICATION : Submit
    PENDING_VERIFICATION --> VERIFIED : Verifier Approves
    PENDING_VERIFICATION --> REJECTED : Verifier Rejects
```

- `DRAFT`: Editable by `OPERATOR+`; not in `GSI1`.
- `PENDING_VERIFICATION`: Frozen; enters `GSI1` (`VERIFYQ#...`); `VERIFIER+` can approve/reject.
- `VERIFIED`: Frozen; leaves `GSI1` (`VERIFYQ#...`); ready for publication.
- `REJECTED`: Frozen; leaves `GSI1` (`VERIFYQ#...`); requires new draft version to revise.

---

## 10. Publication State Machine

States: `NOT_PUBLISHED`, `PUBLISHED`, `SUPERSEDED`, `EXPIRED`, `WITHDRAWN`.
- **Compatibility:** Only `VERIFIED` versions can transition to `PUBLISHED`. `DRAFT` and `REJECTED` can only be `NOT_PUBLISHED`.

---

## 11. Complete Transition Matrix (14 Transitions)

1. `TR-01` **Draft Create** (`[*] → DRAFT`, `OPERATOR+`, `AP-010`)
2. `TR-02` **Draft Edit** (`DRAFT → DRAFT`, `OPERATOR+`, `AP-012`)
3. `TR-03` **Submit** (`DRAFT → PENDING_VERIFICATION`, `OPERATOR+`, adds `GSI1` `VERIFYQ#`)
4. `TR-04` **Verify** (`PENDING_VERIFICATION → VERIFIED`, `VERIFIER+`, `AP-014`, removes `VERIFYQ#`)
5. `TR-05` **Reject** (`PENDING_VERIFICATION → REJECTED`, `VERIFIER+`, `AP-015`, removes `VERIFYQ#`)
6. `TR-06` **Initial Publish** (`VERIFIED/NOT_PUBLISHED → PUBLISHED`, `VERIFIER+`, `AP-017`, creates `CURRENT` + `SUBJLOCK`)
7. `TR-07` **Correction Create** (`PUBLISHED → new DRAFT`, `OPERATOR+`, `AP-010`/`AP-012`)
8. `TR-08` **Correction Verify** (`PENDING_VERIFICATION → VERIFIED`, `VERIFIER+`, `AP-014`)
9. `TR-09` **Conflict Detect** (`ReconciliationRecord → PENDING`, Internal, `AP-022`, adds `CONFLICTQ#`)
10. `TR-10` **Conflict Resolve** (`PENDING → RESOLVED`, `VERIFIER+`, `AP-024`, removes `CONFLICTQ#`)
11. `TR-11` **Supersede** (`Old PUBLISHED → SUPERSEDED`, `New VERIFIED → PUBLISHED`, `VERIFIER+`, `AP-025`, updates `CURRENT`)
12. `TR-12` **Withdraw** (`PUBLISHED → WITHDRAWN`, `VERIFIER+`/`OPERATOR+` per amendment, `AP-031`, deletes `CURRENT`, releases `SUBJLOCK`)
13. `TR-13` **Expire** (`PUBLISHED → EXPIRED`, Maintenance, `AP-030`, deletes `CURRENT`, releases `SUBJLOCK`)
14. `TR-14` **History Read** (Read-only, `OPERATOR+`, `AP-018`/`AP-019`)

---

## 12. Verification Decisions & 13. Content Fingerprints

- `VerificationDecision` remains embedded in `AnnouncementVersion` (`verifiedBy`, `verifiedAt`, `rejectionReason`, `contentFingerprint`) plus an `AuditEvent`.
- **Content Fingerprint:** Deterministic SHA-256 hash of normalized `(title, body, category, priority, domainAttributes, subjectReference, expiresAt)`—excludes mutable operational metadata. Proves exact content integrity, not real-world truth.

---

## 14. Initial Publication & 15. Correction and Supersession

- **Initial Publication (`AP-017`):** `TransactWriteItems` updates `AnnouncementVersion` (`PUBLISHED`), `Announcement` (`currentlyPublishedVersion`), creates `CurrentPublication` (`SK = CURRENT`), acquires `SUBJLOCK` (if required), and writes `AuditEvent`.
- **Supersession (`AP-025`):** Atomically marks old version `SUPERSEDED`, new version `PUBLISHED`, updates `CurrentPublication` (`publicationRevision + 1`), updates `Announcement.currentlyPublishedVersion`, validates `SUBJLOCK` ownership, and writes `AuditEvent`.

---

## 16. SUBJLOCK Lifecycle

- **Initial Publish:** Conditional `attribute_not_exists(PK)` acquires `SUBJLOCK`.
- **Supersession:** Validates `SUBJLOCK.announcementId == announcementId` (does not recreate).
- **Withdrawal / Expiration:** Conditionally deletes `SUBJLOCK` only if `SUBJLOCK.publicationRevision == expectedRevision` (prevents deleting a newer publication's lock).
- **`GENERAL` Announcements:** Never use `SUBJLOCK`.

---

## 17. Reconciliation Record Lifecycle

`ReconciliationRecord` (`RECON#<reconId>`) tracks `NEW`, `UPDATE`, `AMBIGUOUS`, `CONFLICT` candidates. Pending conflicts enter `GSI1` (`CONFLICTQ#`) without altering `CurrentPublication` until a `VERIFIER+` resolves them (`AP-024`).

---

## 18. Withdrawal (Amendment)

- **Permission Clarification:** `OPERATOR` may withdraw `DRAFT`s; withdrawing a `PUBLISHED` announcement (`AP-031`) requires `VERIFIER` or `TENANT_ADMIN` (or explicit `WITHDRAW_PUBLISHED` permission) + mandatory `reason`, deleting `CurrentPublication` and releasing `SUBJLOCK` while preserving all `AnnouncementVersion`s and `AuditEvent`s.

---

## 19. Expiration

- Public reads (`AP-032`, `AP-033`) always filter `expiresAt > now`.
- Background expiration (`AP-030`) validates `publicationRevision` before deleting `CurrentPublication` and releasing `SUBJLOCK` so it cannot race with a concurrent supersession.

---

## 20. Version-Specific Translations

- Keyed by `TRANSLATION#<sixDigitVersion>#<language>`.
- Bound to `sourceContentFingerprint`. A v1 translation is **never** served for v2; if v2 translation is `PENDING`/`FAILED`, fallback safely to v2's verified source text.

---

## 21. Audit Events

12 event types: `DRAFT_CREATED`, `DRAFT_UPDATED`, `SUBMITTED_FOR_VERIFICATION`, `VERSION_VERIFIED`, `VERSION_REJECTED`, `ANNOUNCEMENT_PUBLISHED`, `CORRECTION_SUBMITTED`, `CONFLICT_DETECTED`, `CONFLICT_RESOLVED`, `VERSION_SUPERSEDED`, `ANNOUNCEMENT_WITHDRAWN`, `ANNOUNCEMENT_EXPIRED`. Each records `eventId`, `tenantId`, `venueId`, `announcementId`, `versionNumber`, `actorId`, `timestamp`, `reason`, and `correlationId`.

---

## 22. Out-of-Order Announcements

Distinguish `sourceOccurredAt` (operator/AI supplied) from `receivedAt`, `createdAt`, `verifiedAt`, and `publishedAt` (server UTC). Delayed messages enter `DRAFT` / `ReconciliationRecord` for human review—never auto-overwriting `CurrentPublication`.

---

## 23. Public Feed Consistency

Per Step 4.6, `GSI1` candidates are revalidated against `CurrentPublication` (`SK = CURRENT`) and filtered `expiresAt > now` so stale GSI entries never serve superseded/withdrawn items.

---

## 24. Transactional Authorization

Critical transactions (`AP-014`, `AP-017`, `AP-025`, `AP-031`) include `ConditionCheck` on `OperatorMembership` (`status == ACTIVE`, required role, venue scope).

---

## 25. Six-Domain Scenarios

All 6 domains (Railways `TRAIN:12951`, Airports `FLIGHT:AI-402`, Hospitals `CLINIC:ORTHO-OPD` with zero patient PII, Universities `COURSE:CS-301`, Weddings `EVENT:SANGEET`, Festivals `STAGE:MAIN`) plus `GENERAL` announcements execute the exact same `TR-01`–`TR-14` lifecycle.

---

## 26. Lifecycle Invariants (`VER-001`–`VER-018`)

- `VER-001` Stable `announcementId`; `VER-002` Monotonic `versionNumber`; `VER-003` Immutable finalized content; `VER-004` Exact-version verification; `VER-005` Transactional auth; `VER-006` Valid state transitions; `VER-007` Single `CurrentPublication`; `VER-008` No auto-overwrite; `VER-009` Atomic supersession; `VER-010` Historical preservation; `VER-011` Read-time expiration; `VER-012` Auditable withdrawal; `VER-013` Conditional `SUBJLOCK`; `VER-014` Version-bound translations; `VER-015` Out-of-order review; `VER-016` Optimistic locking; `VER-017` Idempotency; `VER-018` Append-only audits.

---

## 27. Transaction Boundaries

All 11 atomic write groups fit well within DynamoDB's `TransactWriteItems` limit (**100 actions / 4 MB**), with no two actions targeting the same item in a single transaction.

---

## 28. Traceability & 29. Planned Tests

- Mapped `VER-001`–`VER-018` to `DB-FR-*`, `DB-BR-*`, and `AP-001`–`AP-038`.
- Planned unit/integration tests cover version allocation races, invalid transitions, TOCTOU membership revocation, `SUBJLOCK` contention, expiration-vs-supersession races, and stale translation/GSI filtering.

---

## 30. Architecture Amendments

1. **Withdrawal Permission:** Clarified that withdrawing a `PUBLISHED` announcement (`AP-031`) requires `VERIFIER` or `TENANT_ADMIN` (not `OPERATOR` alone).

---

## 31. MVP Scope & 32. Deferred Features

- **MVP (Day 1):** `DRAFT`, `PENDING_VERIFICATION`, `VERIFIED`, `REJECTED`, `PUBLISHED`, `SUPERSEDED`, `WITHDRAWN`, `EXPIRED`, `SUBJLOCK`, `AuditEvent`.
- **Deferred (Day 2):** `ReconciliationRecord`, `Translation` fallback, `ProcessingJob`.

---

## 33. Risks & Unresolved Decisions

- Idempotency key scoping (`tenantId` + `operation` vs. adding `venueId` + caller `sub`) and conditional-write expressions are deferred to Step 4.8.

---

## 34. Acceptance Criteria for Step 4.7

- [x] Announcement aggregate, version allocation, verification/publication state machines, `SUBJLOCK`, withdrawal, expiration, translations, and 18 invariants documented.
- [x] No Java files, `pom.xml`, or AWS resources created or modified.

---

## 35. Inputs for Step 4.8 (Idempotency, Concurrency Control & Conditional Expressions)

Step 4.8 will finalize:
- Exact DynamoDB `ConditionExpression`s for `aggregateRevision`, `draftRevision`, `publicationRevision`, `SUBJLOCK`, and `OperatorMembership`.
- Scoped `IdempotencyRecord` lifecycle, request fingerprints, and retry/failure recovery.

---

## References
- Amazon DynamoDB `TransactWriteItems` & Conditional Writes: AWS DynamoDB Developer Guide
