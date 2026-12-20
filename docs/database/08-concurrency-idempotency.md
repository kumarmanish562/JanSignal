# JanSignal — Concurrency Control, Idempotency & Conditional Expressions (Step 4.8)

**Document Status:** Final Milestone 4 Design Handoff (Step 4.8)  
**Target Table:** `jansignal-{env}-core`  
**Verified Baseline:** 38 access patterns (`AP-001`–`AP-038`), 14 lifecycle transitions (`TR-01`–`TR-14`), 18 invariants (`VER-001`–`VER-018`), 26 planned test scenarios.

---

## 1. Final Revision Strategy

| Attribute | Location | Initial | Increment Rule | Purpose |
| :--- | :--- | :--- | :--- | :--- |
| `aggregateRevision` | `Announcement` (`META`) | `1` | `+ 1` on every `META` mutation | Prevents concurrent version allocation & pointer races. |
| `draftRevision` | `AnnouncementVersion` (`VERSION#<v>`) | `1` | `+ 1` on `DRAFT` edit | Prevents lost draft edits (`AP-012`). |
| `publicationRevision` | `Announcement` (`META`) & `CurrentPublication` (`CURRENT`) | `0` (before first publish) | `META.publicationSequence + 1` | **Persistent monotonic counter** on `META` copied to `CURRENT`; prevents revision reuse if `CURRENT` is deleted and recreated. |
| `membershipRevision` | `OperatorMembership` (`OP#<iss>#<sub>`) | `1` | `+ 1` on role/venue/status change | Detects concurrent permission changes during critical writes. |

*(Never use timestamps alone for concurrency control; stale revisions always return `409 Conflict`.)*

---

## 2. Idempotency Key and Record Design

**Amendment to Step 4.4:** Scope idempotency by `(tenantId, venueIdOrGlobal, operationType, callerHash, idempotencyKey)` to prevent cross-venue and cross-caller collisions.

- **`PK` (Venue-scoped):** `TENANT#<tenantId>#VENUE#<venueId>#IDEM#<op>#<callerHash>`
- **`PK` (Tenant-level, no venue):** `TENANT#<tenantId>#GLOBAL#IDEM#<op>#<callerHash>`
- **`SK`:** `KEY#<idempotencyKey>`
- **`callerHash`:** First 16 hex chars of `SHA-256(issuer + "#" + sub)` (non-sensitive, canonical).
- **Validation:** `idempotencyKey` must be `1..64` chars (`a-zA-Z0-9-_`), no `#` or whitespace.
- **Attributes:** `requestHash` (SHA-256), `status` (`COMPLETED` or `IN_PROGRESS`), `responseStatus`, `resourceId`, `createdAt`, `expiresAt` (logical + TTL).

---

## 3. Fingerprint Strategy

- **Request Idempotency Fingerprint (`requestHash`):** `SHA-256` of canonical JSON containing `(operationType, tenantId, venueId, targetIds, expectedRevisions, normalizedPayload)`. Excludes HTTP headers, timestamps, and trace IDs.
- **Distinctions:**
  - *Request Fingerprint:* Exact API retry detection.
  - *Content Fingerprint:* Exact `AnnouncementVersion` content integrity (`VER-004`).
  - *Semantic Duplicate:* `GSI2` candidate matching (`AP-021`).
  - *Subject Occurrence:* `SubjectReference` (`subjectType`, `subjectIdentifier`, `occurrenceKey`).

---

## 4. Idempotency Lifecycle

- **Synchronous DynamoDB-Only Operations (Preferred):** Atomically `Put` `IdempotencyRecord` (`status = COMPLETED`) **inside the same `TransactWriteItems`** as the business mutation. Eliminates `IN_PROGRESS` reservation overhead.
- **Asynchronous / External Operations:** Reserve with `status = IN_PROGRESS` (`attribute_not_exists(PK)`), then update to `COMPLETED` or delete on failure.
- **Behavior:**
  - *First Request:* Executes transaction + writes `COMPLETED` record.
  - *Identical Retry (`requestHash` matches, `expiresAt > now`):* Revalidate caller authorization, then return stored `responseStatus` + `resourceId`.
  - *Same Key, Different `requestHash`:* Reject with `409 Conflict`.
  - *Concurrent Identical Requests:* Second transaction fails with `TransactionCanceledException` (`ConditionalCheckFailed`); caller reads `IdempotencyRecord` and returns stored result.
  - *Retention:* **24 hours** configurable MVP retention. Always check `expiresAt > now` in Java—never rely on DynamoDB TTL alone.

---

## 5. Conditional Expression Catalog

*(Using `#` expression attribute name aliases for reserved words like `#status`, `#role`.)*

1. **Unique Record Creation (`PutItem`):** `attribute_not_exists(PK)` → `409` on fail.
2. **Version Allocation (`META`):** `aggregateRevision = :expAggRev` → `409` on fail.
3. **Draft Editing (`VERSION#<v>`):** `#verStatus = :draft AND draftRevision = :expDraftRev` → `409` on fail.
4. **Draft Submission (`VERSION#<v>`):** `#verStatus = :draft AND draftRevision = :expDraftRev` → `409` on fail.
5. **Verification (`VERSION#<v>`):** `#verStatus = :pending` → `409` on fail.
6. **Rejection (`VERSION#<v>`):** `#verStatus = :pending` → `409` on fail.
7. **Initial Publication (`VERSION#<v>` + `CURRENT`):** `VERSION#<v>`: `#verStatus = :verified`; `CURRENT`: `attribute_not_exists(PK)` → `409` on fail.
8. **Supersession (`Old` + `New` + `CURRENT`):** `Old`: `#pubStatus = :published`; `New`: `#verStatus = :verified`; `CURRENT`: `publicationRevision = :expPubRev` → `409` on fail.
9. **Conflict Resolution (`RECON#<id>`):** `#status = :pending` → `409` on fail.
10. **Withdrawal (`CURRENT`):** `publicationRevision = :expPubRev` → `409` on fail.
11. **Expiration (`CURRENT`):** `publicationRevision = :expPubRev AND expiresAt <= :now` → `409` (no-op if superseded).
12. **PublicVenueLookup (`PUBVENUE#<slug>`):** `attribute_not_exists(PK)` → `409` on fail.
13. **SUBJLOCK Acquisition (`SUBJLOCK#<hash>`):** `attribute_not_exists(PK)` → `409` (conflict).
14. **SUBJLOCK Ownership Validation:** `announcementId = :annId` → `409` on fail.
15. **SUBJLOCK Release (`Delete`):** `announcementId = :annId AND publicationRevision = :expPubRev` → `409` (prevents releasing newer lock).
16. **Idempotency Creation (`Put`):** `attribute_not_exists(PK) OR expiresAt <= :now` → `409` / retry read.
17. **Transactional Membership Auth (`ConditionCheck`):** `#status = :active AND membershipRevision = :expMemRev AND contains(#roles, :reqRole) AND (size(venueIds) = :zero OR contains(venueIds, :venueId))`.

---

## 6. Transaction Matrix

*(Each row is a single `TransactWriteItems` call; no two actions target the same item.)*

| Operation | `ConditionCheck` | `Put` | `Update` | `Delete` | Failure Mapping |
| :--- | :--- | :--- | :--- | :--- | :--- |
| **Draft Create (`AP-010`)** | Membership, Venue (`ACTIVE`) | `META`, `VERSION#1`, `AUDIT`, `IDEM` | — | — | `409` / `403` |
| **Version Alloc (`AP-010`)** | Membership | `VERSION#<n>`, `AUDIT`, `IDEM` | `META` (`aggregateRevision`) | — | `409` |
| **Verify / Reject (`AP-014`/`015`)** | Membership (`VERIFIER+`) | `AUDIT`, `IDEM` | `VERSION#<v>` (remove `GSI1PK`) | — | `409` / `403` |
| **Initial Publish (`AP-017`)** | Membership (`VERIFIER+`), Venue | `CURRENT`, `SUBJLOCK` (if req), `AUDIT`, `IDEM` | `META`, `VERSION#<v>` | — | `409` / `403` |
| **Supersession (`AP-025`)** | Membership (`VERIFIER+`), `SUBJLOCK` | `AUDIT`, `IDEM` | `META`, `Old` (`SUPERSEDED`), `New` (`PUBLISHED`), `CURRENT` | — | `409` / `403` |
| **Withdraw (`AP-031`)** | Membership (`VERIFIER+`/`ADMIN`) | `AUDIT`, `IDEM` | `META`, `VERSION#<v>` (`WITHDRAWN`) | `CURRENT`, `SUBJLOCK` | `409` / `403` |
| **Expire (`AP-030`)** | — | `AUDIT` | `META`, `VERSION#<v>` (`EXPIRED`) | `CURRENT`, `SUBJLOCK` | `409` (no-op) |

---

## 7. Transactional Authorization

`OperatorMembership` roles apply uniformly across `venueIds` (empty = all venues in tenant) for MVP simplicity. Every critical write includes `ConditionCheck` on `OperatorMembership` (`status = ACTIVE`, `membershipRevision`, `roles`, `venueIds`) plus `Venue` (`status = ACTIVE`).

---

## 8. Subject Ownership Safeguards

- **Lock Key:** `PK = TENANT#<tenantId>#VENUE#<venueId>#SUBJLOCK#<subjectHash>`, `SK = <category>` where `subjectHash = SHA-256(domainType + "#" + subjectType + "#" + subjectIdentifier + "#" + occurrenceKey)`.
- **Rules:** Acquired on `AP-017` (`attribute_not_exists(PK)`), validated on `AP-025` (`announcementId == :annId`), and released on `AP-030`/`AP-031` only if `publicationRevision == :expPubRev`. `GENERAL` announcements never use `SUBJLOCK`.

---

## 9. Retry and Failure Handling

- **Never Auto-Retry:** `ConditionalCheckFailedException` (stale revision / auth / `SUBJLOCK` conflict) → map to `409` or `403`.
- **Bounded Retry with Exponential Backoff + Jitter:** `ProvisionedThroughputExceededException`, `TransactionConflictException` (transient), `5xx`.
- **SDK `ClientRequestToken`:** DynamoDB's 10-minute `ClientRequestToken` is **not** a replacement for `IdempotencyRecord` (24h). On uncertain network timeouts, query `IdempotencyRecord` (`AP-027`) before retrying.

---

## 10. Planned Tests

*(Planned, not yet executed.)*
17 focused concurrency/idempotency tests: concurrent version allocation, concurrent draft updates, duplicate retries, key reuse with different payload, cross-venue/cross-caller key isolation, concurrent first publish, concurrent supersession, transaction rollback, membership/role/venue revocation mid-publish, expiration-vs-supersession race, withdrawal-vs-publish race, uncertain transaction outcome, publication revision reuse prevention, and `SUBJLOCK` violations.

---

## 11. Architecture Amendments

1. **Persistent `publicationSequence` on `META`:** Prevents `publicationRevision` reuse after `CURRENT` deletion.
2. **Venue + Caller-Scoped Idempotency:** `PK` includes `VENUE#<venueId>` (or `GLOBAL`) and `callerHash`.
3. **Synchronous `COMPLETED` Idempotency:** Written atomically in `TransactWriteItems` without `IN_PROGRESS` overhead.

---

## 12. Implementation Handoff for Steps 4.9–4.14

Step 4.9 is ready to begin actual **AWS SDK v2 (`software.amazon.awssdk:dynamodb-enhanced`) + Java persistence implementation** in `backend/pom.xml` and `com.nobitech.jansignal` feature packages.

---

## References
- Amazon DynamoDB `TransactWriteItems`, `ConditionExpression`, & `ClientRequestToken` (10-minute window): AWS DynamoDB API Reference
