# JanSignal — Universal DynamoDB Partition Key & Sort Key Design (Step 4.4)

**Document Status:** Draft for Milestone 4, Step 4.4  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Table:** `jansignal-{env}-core` (Single-Table Architecture)  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

This document defines the exact **Partition Key (`PK`)** and **Sort Key (`SK`)** formats for JanSignal's single-table DynamoDB architecture (`jansignal-{env}-core`), building on:
- **Step 4.1** ([01-database-requirements.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/01-database-requirements.md)): 21 `DB-FR`, 12 `DB-NFR`, 15 `DB-BR`.
- **Step 4.2** ([02-access-patterns.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/02-access-patterns.md)): 38 access patterns (`AP-001`–`AP-038`).
- **Step 4.3** ([03-database-architecture.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/03-database-architecture.md)): Single-table architecture with 12 standalone entities.

Per Step 4.4 boundaries, this document **does not** finalize Global Secondary Index (`GSI`) names, key formats, or projections (those belong to Step 4.5).

---

## 2. Existing Repository Inspection

- **Step 4.1–4.3 Verified:** Counts confirmed (`21` FR, `12` NFR, `15` BR, `38` APs, `1` physical table `jansignal-{env}-core`).
- **Codebase Status:** Java 21, Spring Boot `4.2.0`, `SecurityConfig.java`, `pom.xml`, and `FoundationIntegrationTests.java` remain untouched.

---

## 3. Confirmed Physical Database Architecture

- **Table:** `jansignal-{env}-core` (`local`, `dev`, `prod`).
- **Primary Key Attributes:** String `PK` (Partition Key) and String `SK` (Sort Key).
- **AWS DynamoDB Limits (Verified):** Max `PK` size = **2,048 bytes**; max `SK` size = **1,024 bytes**; max item size = **400 KB**; `TransactWriteItems` = **100 actions / 4 MB**.

---

## 4. Primary Key Design Principles

1. **Uniqueness:** Every item in `jansignal-{env}-core` is uniquely identified by `(PK, SK)`.
2. **Co-Location:** Related items queried together (e.g., `Announcement` + `AnnouncementVersion` + `CurrentPublication` + `AuditEvent` + `Translation`) share the same `PK`.
3. **Lexicographic Ordering:** Fixed-width zero-padded versions and canonical UTC timestamps ensure `SK` string sorting matches chronological/numeric order.
4. **No Sensitive Data in Keys:** Never place raw user messages, patient PII, or credentials in `PK` or `SK`.

---

## 5. Canonical Key Naming Conventions

| Prefix | Entity / Concept | Format / Rules |
| :--- | :--- | :--- |
| `TENANT#<tenantId>` | Tenant root | Lowercase alphanumeric + hyphen (`a-z0-9-`), max 36 chars |
| `VENUE#<venueId>` | Venue | Lowercase alphanumeric + hyphen, max 36 chars |
| `DOMAINCFG#<domainType>` | Domain configuration | Uppercase enum (`RAILWAY`, `AIRPORT`, `HOSPITAL`, `UNIVERSITY`, `WEDDING`, `FESTIVAL`) |
| `OP#<issuer>#<sub>` | Operator membership | Cognito issuer hash/alias + `sub` (UUID) |
| `ANN#<announcementId>` | Announcement aggregate | ULID/UUIDv4, max 36 chars |
| `VERSION#<v>` | Announcement version | 6-digit zero-padded (`000001`–`999999`) |
| `CURRENT` | Current publication | Literal constant |
| `AUDIT#<ts>#<eventId>` | Audit event | UTC ISO-8601 + ULID/UUID |
| `RECON#<reconId>` | Reconciliation record | ULID/UUID |
| `IDEM#<op>#<key>` | Idempotency record | Operation name + client key (max 64 chars) |
| `TRANSLATION#<v>#<lang>` | Translation | 6-digit version + BCP-47 lowercase (`en`, `hi`, `ta`) |
| `JOB#<jobId>` | Processing job | ULID/UUID |
| `PUBVENUE#<qrOrSlug>` | Public venue uniqueness lookup | Normalized lowercase slug/QR ID |

---

## 6. Identifier Encoding and Validation

- **Delimiter Safety:** `#` is reserved as the key segment delimiter. All input IDs (`tenantId`, `venueId`, `announcementId`, `idempotencyKey`, `qrOrSlug`) **must** be validated in Java to reject `#`, whitespace, and control characters.
- **Case Normalization:** `tenantId`, `venueId`, `qrOrSlug`, and `languageCode` are normalized to lowercase; `domainType` and `subjectType` to uppercase.

---

## 7. Complete Entity Key Catalog

| # | Entity | Exact `PK` Template | Exact `SK` Template | Example `PK` / `SK` | Ops | Priority |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| 1 | **Tenant** | `TENANT#<tenantId>` | `META` | `TENANT#wr-rail` / `META` | `GetItem`, `PutItem` | P0 |
| 2 | **Venue** | `TENANT#<tenantId>` | `VENUE#<venueId>` | `TENANT#wr-rail` / `VENUE#mmct` | `GetItem`, `Query`, `PutItem` | P0 |
| 3 | **DomainConfiguration** | `DOMAINCFG#<domainType>` | `VERSION#<v>` | `DOMAINCFG#HOSPITAL` / `VERSION#000001` | `GetItem`, `PutItem` | P0 |
| 4 | **OperatorMembership** | `TENANT#<tenantId>` | `OP#<issuer>#<sub>` | `TENANT#wr-rail` / `OP#cog1#u-123` | `GetItem`, `Query`, `PutItem` | P0 |
| 5 | **Announcement** | `TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>` | `META` | `TENANT#wr-rail#VENUE#mmct#ANN#a1` / `META` | `GetItem`, `TransactWriteItems` | P0 |
| 6 | **AnnouncementVersion** | `TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>` | `VERSION#<v>` | `...#ANN#a1` / `VERSION#000001` | `GetItem`, `Query`, `TransactWriteItems` | P0 |
| 7 | **CurrentPublication** | `TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>` | `CURRENT` | `...#ANN#a1` / `CURRENT` | `GetItem`, `TransactWriteItems` | P0 |
| 8 | **ReconciliationRecord** | `TENANT#<tenantId>#VENUE#<venueId>` | `RECON#<reconId>` | `TENANT#wr-rail#VENUE#mmct` / `RECON#r1` | `GetItem`, `TransactWriteItems` | P1 |
| 9 | **IdempotencyRecord** | `TENANT#<tenantId>#IDEM#<op>` | `KEY#<idempotencyKey>` | `TENANT#wr-rail#IDEM#PUBLISH` / `KEY#k1` | `GetItem`, `PutItem`, `UpdateItem` | P0 |
| 10 | **AuditEvent** | `TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>` | `AUDIT#<ts>#<eventId>` | `...#ANN#a1` / `AUDIT#2026-12-17T08:00:00.000Z#e1` | `Query`, `TransactWriteItems` | P0 |
| 11 | **Translation** | `TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>` | `TRANSLATION#<v>#<lang>` | `...#ANN#a1` / `TRANSLATION#000001#hi` | `GetItem`, `Query`, `PutItem` | P1 |
| 12 | **ProcessingJob** | `TENANT#<tenantId>#VENUE#<venueId>` | `JOB#<jobId>` | `TENANT#wr-rail#VENUE#mmct` / `JOB#j1` | `GetItem`, `PutItem`, `UpdateItem` | P1 |
| 13 | **PublicVenueLookup** *(Amendment)* | `PUBVENUE#<qrOrSlug>` | `META` | `PUBVENUE#mmct-qr-01` / `META` | `GetItem`, `TransactWriteItems` | P0 |

---

## 8. Example DynamoDB Items

- **Announcement Meta:** `PK = TENANT#apollo#VENUE#delhi-main#ANN#01JFA...`, `SK = META`, `latestCreatedVersion = 2`, `latestVerifiedVersion = 1`, `currentlyPublishedVersion = 1`.
- **CurrentPublication:** `PK = TENANT#apollo#VENUE#delhi-main#ANN#01JFA...`, `SK = CURRENT`, `publishedVersion = 1`, `title = "Orthopedic OPD Delay"`, `expiresAt = "2026-12-17T18:00:00.000Z"`.

---

## 9. Announcement Aggregate Key Structure

Using `PK = TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>` co-locates:
- `SK = META` (aggregate pointers)
- `SK = CURRENT` (authoritative public projection)
- `SK = VERSION#<zeroPaddedVersion>` (immutable version history)
- `SK = AUDIT#<canonicalTimestamp>#<eventId>` (chronological audit trail)
- `SK = TRANSLATION#<zeroPaddedVersion>#<language>` (version-specific translations)

Prefix queries (`begins_with(SK, "VERSION#")`, `begins_with(SK, "AUDIT#")`, `begins_with(SK, "TRANSLATION#000001#")`) cleanly isolate each collection without cross-contamination.

---

## 10. Version and Timestamp Encoding

- **Version Encoding:** 6-digit zero-padded integer (`000001` to `999999`). Preserves numeric order in string `SK` queries (`ScanIndexForward = true` for ascending, `false` for descending).
- **Timestamp Encoding:** Canonical UTC ISO-8601 with millisecond precision (`yyyy-MM-dd'T'HH:mm:ss.SSS'Z'`), followed by `#<eventId>` as a deterministic tie-breaker.

---

## 11. Universal Subject Identity

- `SubjectReference` is embedded in `Announcement` (`META`) and `CurrentPublication` (`CURRENT`): `subjectType` + `subjectIdentifier` + `occurrenceKey` (e.g., `TRAIN` + `12951` + `2026-12-17`, or `GENERAL` + `null` + `2026-12-17`).
- **GSI for Candidate Matching:** Step 4.5 will define a GSI to query active announcements by `(tenantId, venueId, subjectType, subjectIdentifier, occurrenceKey)` (`AP-020`).

---

## 12. Six-Domain Examples

All six domains use the exact same `PK`/`SK` structure:
1. **Railways:** `TENANT#wr-rail#VENUE#mmct#ANN#a1` (`TRAIN:12951` / `2026-12-17`).
2. **Airports:** `TENANT#igia#VENUE#t3#ANN#a2` (`FLIGHT:AI-402` / `2026-12-17`).
3. **Hospitals:** `TENANT#apollo#VENUE#delhi#ANN#a3` (`CLINIC:ORTHO-OPD` / `2026-12-17-AM`).
4. **Universities:** `TENANT#iitd#VENUE#main#ANN#a4` (`COURSE:CS-301` / `2026-12-17T10:00`).
5. **Weddings:** `TENANT#sharma-wed#VENUE#garden#ANN#a5` (`EVENT:SANGEET` / `2026-12-17`).
6. **Festivals:** `TENANT#nh7#VENUE#pune#ANN#a6` (`STAGE:MAIN` / `2026-12-17-NIGHT`).

---

## 13. Tenant and Venue Scope

- `TENANT#<tenantId>` groups `Tenant` (`META`), `Venue` (`VENUE#<venueId>`), and `OperatorMembership` (`OP#<issuer>#<sub>`).
- User-supplied `tenantId`/`venueId` are **never** trusted alone; Java services must construct keys from verified Cognito `sub` + `OperatorMembership` (`AP-008`, `AP-009`).

---

## 14. Public Venue Identifier Design (Architecture Amendment)

- **Issue Identified:** Step 4.3 proposed a GSI on `Venue` for `qrCodeId`/`publicSlug` (`AP-007`), but **DynamoDB GSIs cannot enforce uniqueness**.
- **Amendment:** Add a lightweight `PublicVenueLookup` record (`PK = PUBVENUE#<qrOrSlug>`, `SK = META`) created atomically with `Venue` (`AP-003`) using `attribute_not_exists(PK)`. This guarantees globally unique QR/slug identifiers.

---

## 15. Operator Membership Keys

- `PK = TENANT#<tenantId>`, `SK = OP#<issuer>#<sub>` enables strongly consistent `GetItem` for `AP-008` and `AP-009`.
- Reverse lookup (*"list all tenants/venues for user `sub`"*) is deferred to a GSI in Step 4.5.

---

## 16. Current Publication Keys

- `PK = TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>`, `SK = CURRENT` guarantees at most one `CurrentPublication` per `Announcement`.
- `Announcement.currentlyPublishedVersion` (`META`) and `CurrentPublication.publishedVersion` (`CURRENT`) are updated atomically in `TransactWriteItems` (`AP-017`, `AP-025`).

---

## 17. Idempotency Keys

- `PK = TENANT#<tenantId>#IDEM#<operationType>`, `SK = KEY#<idempotencyKey>` isolates keys by tenant and operation, preventing cross-operation collisions (`AP-027`–`AP-029`).

---

## 18. Audit and Reconciliation Keys

- Announcement-level audits live in `PK = TENANT#<tenantId>#VENUE#<venueId>#ANN#<announcementId>`, `SK = AUDIT#<ts>#<eventId>`.
- Venue-level reconciliation conflicts live in `PK = TENANT#<tenantId>#VENUE#<venueId>`, `SK = RECON#<reconId>`.

---

## 19. Translation and Processing Job Keys

- `Translation`: `SK = TRANSLATION#<v>#<lang>` (never collides with `VERSION#<v>`).
- `ProcessingJob`: `PK = TENANT#<tenantId>#VENUE#<venueId>`, `SK = JOB#<jobId>`.

---

## 20. Access Pattern Traceability Matrix (Summary of All 38 Patterns)

- **Directly Supported by Base Table `PK`/`SK` (29 patterns):**
  - Exact `GetItem`: `AP-002`, `AP-004`, `AP-006`, `AP-007` *(via `PublicVenueLookup`)*, `AP-008`, `AP-009`, `AP-011`, `AP-016`, `AP-018`, `AP-027`, `AP-033`, `AP-035`, `AP-037`.
  - Base Table `Query`: `AP-005`, `AP-019`.
  - Conditional/Transactional Writes: `AP-001`, `AP-003`, `AP-010`, `AP-012`, `AP-014`, `AP-015`, `AP-017`, `AP-022`, `AP-024`, `AP-025`, `AP-026`, `AP-028`, `AP-029`, `AP-030`, `AP-031`, `AP-036`.
- **Requires Secondary Index (GSI) in Step 4.5 (9 patterns):**
  - `AP-013` (Pending verification queue), `AP-020` (Subject/occurrence matching), `AP-021` (Semantic duplicate candidate scan), `AP-023` (Conflict review queue), `AP-032` (Public venue feed), `AP-034` (Tenant/venue-wide audit history), `AP-038` (Failed processing jobs). *(Note: `AP-007` is now base-table `GetItem` via `PublicVenueLookup`, and `AP-008` reverse user lookup will also use a GSI in Step 4.5.)*

---

## 21. Collision and Hot Partition Analysis

- **Delimiter Collisions:** Prevented by strict Java validation rejecting `#` in all IDs.
- **Hot Partitions:** Public venue feeds (`AP-032`) will be served via a venue-scoped GSI in Step 4.5; `Announcement` `PK`s naturally distribute writes across `announcementId`.

---

## 22. Security and Privacy Considerations

- Cognito `issuer` + `sub` scoped in `OP#<issuer>#<sub>`.
- Zero patient PII or credentials in any `PK` or `SK`.

---

## 23. Architecture Adjustments

1. **Added `PublicVenueLookup` (`PK = PUBVENUE#<qrOrSlug>`, `SK = META`):** Necessary because GSIs cannot enforce uniqueness (`AP-007`).

---

## 24. Risks and Unresolved Decisions

- **GSI Design:** Deferred to Step 4.5 (`AP-013`, `AP-020`, `AP-021`, `AP-023`, `AP-032`, `AP-034`, `AP-038`).

---

## 25. Acceptance Criteria for Step 4.4

- [x] Exact `PK` and `SK` templates defined for all 12 entities + `PublicVenueLookup`.
- [x] All 38 access patterns mapped to base-table operations or flagged for Step 4.5 GSIs.
- [x] No physical GSI names/keys finalized; no Java/`pom.xml` changes.

---

## 26. Inputs for Step 4.5 (Secondary Index Design)

Step 4.5 will design GSIs for:
- **Public Venue Feed (`AP-032`)**
- **Pending Verification Queue (`AP-013`)**
- **Subject & Occurrence Matching (`AP-020`, `AP-021`)**
- **Conflict Review Queue (`AP-023`)**
- **Tenant/Venue Audit History (`AP-034`)**
- **Failed Processing Jobs (`AP-038`)**
- **Reverse Operator Membership Lookup** (list tenants/venues for a Cognito `sub`)

---

## References (Official AWS DynamoDB Documentation)
- Amazon DynamoDB Key Size Limits (`PK` 2,048 bytes, `SK` 1,024 bytes) & Item Size Limit (400 KB): AWS DynamoDB Developer Guide
