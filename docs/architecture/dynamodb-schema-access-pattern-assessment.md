# Milestone 13.1 — Existing DynamoDB Schema, Data Model and Access-Pattern Assessment

**Status:** PASS (Read-Only Assessment)  
**Date:** 2026-12-19  
**Local Table Verified:** `jansignal-local-core` (`http://127.0.0.1:8000`, `ACTIVE`)  
**Planned Dev Table:** `jansignal-dev-core` (`ap-south-1`)  

---

## 1. Single-Table Schema (`jansignal-local-core`)

```mermaid
flowchart TB
    Table["jansignal-local-core (PK: S, SK: S)"]
    Table --> GSI1["GSI1 (GSI1PK: S, GSI1SK: S) - INCLUDE (15 attrs)"]
    Table --> GSI2["GSI2 (GSI2PK: S, GSI2SK: S) - INCLUDE (6 attrs)"]
    Table --> TTL["TTL: DISABLED locally"]
```

- **Primary Key:** `PK` (HASH, String `S`), `SK` (RANGE, String `S`)
- **GSI1:** `GSI1PK` (S), `GSI1SK` (S), `ProjectionType: INCLUDE` (`announcementId`, `versionNumber`, `publishedVersionNumber`, `title`, `category`, `priority`, `publishedAt`, `expiresAt`, `subjectReference`, `availableLanguages`, `verificationStatus`, `status`, `createdAt`, `action`, `actorId`)
- **GSI2:** `GSI2PK` (S), `GSI2SK` (S), `ProjectionType: INCLUDE` (`announcementId`, `category`, `subjectReference`, `roles`, `venueIds`, `status`)
- **TTL:** `TimeToLiveStatus: DISABLED` locally.

---

## 2. Implemented Item-Type & Key-Format Inventory (`DynamoDbKeyFactory`)

| Entity | Java Class | `PK` Format | `SK` Format |
| :--- | :--- | :--- | :--- |
| Tenant | `TenantItem` | `TENANT#<tenantId>` | `META` |
| Venue | `VenueItem` | `TENANT#<tenantId>` | `VENUE#<venueId>` |
| Public Venue Lookup | `PublicVenueLookupItem` | `PUBVENUE#<qrOrSlug>` | `META` |
| Operator Membership | `OperatorMembershipItem` | `TENANT#<tenantId>` | `OP#<issuer>#<subject>` |
| Announcement Meta | `AnnouncementItem` | `TENANT#<t>#VENUE#<v>#ANN#<a>` | `META` |
| Announcement Version | `AnnouncementVersionItem` | `TENANT#<t>#VENUE#<v>#ANN#<a>` | `VERSION#<06d>` |
| Current Publication | `CurrentPublicationItem` | `TENANT#<t>#VENUE#<v>#ANN#<a>` | `CURRENT` |
| Audit Event | `AuditEventItem` | `TENANT#<t>#VENUE#<v>#ANN#<a>` | `AUDIT#<utcMillis>#<eventId>` |
| Subject Lock | `SubjectLockItem` | `TENANT#<t>#VENUE#<v>#SUBJLOCK#<sha256>` | `<CATEGORY>` |
| Reconciliation | `ReconciliationItem` | `TENANT#<t>#VENUE#<v>` | `RECON#<reconId>` |
| Reconciliation Work | `ReconciliationWorkItem` | `TENANT#<t>#VENUE#<v>#RECONWORK` | `WORK#<workId>` |
| Idempotency | `IdempotencyItem` | `TENANT#<t>#<scope>#IDEM#<op>#<callerSha256>` | `KEY#<key>` |

---

## 3. Universal Six-Domain & Transaction Support

- **Six Domains:** Railway, Airport, Hospital, University, Wedding, and Festival all share `jansignal-local-core` via `domainType`, `subjectType`, `subjectIdentifier`, `occurrenceKey`, `category`, and `location` attributes—no domain-specific tables required.
- **Transactions & Concurrency:** `AnnouncementTransactionRepository` uses `TransactWriteItems` with `ConditionCheck`, optimistic version/revision checks, `IdempotencyItem` deduplication, `SubjectLockItem` ownership, and `ReconciliationWorkItem` leases/claim fencing.
- **IAM Compatibility:** `JanSignalDeveloperAccess` already grants `GetItem`, `PutItem`, `UpdateItem`, `DeleteItem`, `ConditionCheckItem`, `Query`, `BatchGetItem`, `BatchWriteItem`, and `DescribeTable` on `jansignal-dev-core` and `jansignal-dev-core/index/*`.

---

## 4. Preliminary Cloud Table Specification (`jansignal-dev-core`, `ap-south-1`)

- **Table Name:** `jansignal-dev-core`
- **Keys & GSIs:** Identical to `jansignal-local-core` (`PK`/`SK`, `GSI1`, `GSI2` with exact `INCLUDE` projections).
- **Billing, Encryption, Backups, Tags, TTL:** To be finalized in Milestone 13.2 (`PAY_PER_REQUEST` recommended for dev; AWS-owned/managed KMS encryption; PITR optional for dev).
