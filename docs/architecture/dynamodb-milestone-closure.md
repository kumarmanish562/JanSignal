# Milestone 13 — Cloud DynamoDB Milestone Closure (Hackathon MVP Acceleration)

**Status:** CONDITIONAL PASS (Accepted to Unblock S3, Transcribe, Bedrock & Frontend MVP Development)  
**Date:** 2026-12-19  
**Deadline:** December 20, 2026 (AWS Winter Hacks 2026)  
**Table:** `jansignal-dev-core` (`ap-south-1`, `PAY_PER_REQUEST`, `STANDARD`, AWS-owned key, TTL `DISABLED`, PITR `DISABLED`)  

---

## 1. Verified Capabilities

- **Cloud Infrastructure Provisioned (Milestones 13.4–13.5):** `jansignal-dev-core` is `ACTIVE` with `PK`/`SK` (S), `GSI1` (`ACTIVE`, `INCLUDE` 15 attrs), `GSI2` (`ACTIVE`, `INCLUDE` 6 attrs), and 6 verified tags. Temporary `JanSignalDynamoDbProvisioner` assignment was removed; runtime uses `jansignal-dev` (`JanSignalDeveloperAccess`) only.
- **Java SDK SSO Authentication:** `AwsStsAuthenticationIT` passed (`1/1`).
- **Cloud Connectivity (Milestone 13.6):** `DynamoDbCloudConnectivityIT` passed (`1/1`) verifying `DescribeTable`, `TableStatus.ACTIVE`, `PAY_PER_REQUEST`, `PK`/`SK`, `GSI1`, `GSI2`, and `ProfileCredentialsProvider`.
- **Cloud CRUD & Transactions (Milestone 13.7.1):** `DynamoDbCloudPersistenceIT` passed (`1/1`) verifying `PutItem`, strongly consistent `GetItem`, `UpdateItem`, conditional write rejection (`ConditionalCheckFailedException`), base-table `Query`, atomic `TransactWriteItems` commit, `TransactionCanceledException` atomic rollback, and `DeleteItem` cleanup.
- **Six-Domain Workflow Observations (Milestone 13.8.2):** All 6 parameterized domain workflows (`RAILWAY`, `AIRPORT`, `HOSPITAL`, `UNIVERSITY`, `WEDDING`, `FESTIVAL`) completed `createDraft`, idempotency replay, `submitForVerification`, `verifyVersion`, `publishInitial`, and `candidateDiscoveryService.discover` before failing in `finally` cleanup.
- **Ordinary Regression Suite:** `155/155` passed, `0` failures, `0` errors, `0` skipped (`BUILD SUCCESS`, Milestone 13.8.4).
- **Previous DynamoDB Local Baseline:** `35/35` passed (Milestone 12.7.3).

---

## 2. Unverified Items & Outstanding Technical Debt

These items are **not** resolved and are explicitly tracked as post-hackathon / later technical debt:

1. **Failed Six-Domain Cloud Test Cleanup (Milestone 13.8.2):** `JanSignalCloudDomainPersistenceIT` returned `Tests run: 6, Failures: 0, Errors: 6` (`BUILD FAILURE`) due to `DynamoDbKeyFactory.announcementPk(tenantId, venueId, "*")` throwing `IllegalArgumentException` in `finally`. The bug is fixed in code and a clean execution guard (`@EnabledIfSystemProperty(named = "jansignal.cloud.it.enabled", matches = "true")`) is added, but the test has not been re-executed.
2. **Potentially Orphaned Synthetic Cloud Records:** ~48–60 synthetic items under unknown `TENANT#cloud-dom-*` partition keys remain in `jansignal-dev-core` (not logged in Milestone 13.8.2). Cleanup requires a separately authorized, paginated `Scan` + `DeleteItem` or post-hackathon table cleanup. No cloud scan/delete is performed now.
3. **Incomplete Independent `GSI1` Assertions:** Public feed / `GSI1` query paths were exercised indirectly via publication/discovery, not independently asserted in cloud.
4. **Incomplete Cloud Correction & Supersession / Cross-Tenant Tests:** Full cloud `Platform 2` → `Platform 4` correction/supersession and cross-tenant negative authorization checks remain unverified in AWS Cloud (verified locally).
5. **Latest DynamoDB Local Integration Run (Milestone 13.8.4):** `Tests run: 35, Failures: 0, Errors: 2` (`BUILD FAILURE`) — `DynamoDbLocalConnectivityIT` and `ReconciliationAndSupersessionApiIT` hit `15000 ms` `ApiCallTimeoutException` under host load.
6. **Transaction Response-Loss Fault Injection & Runtime Worker Contention:** Deferred past the hackathon MVP.
7. **Automated CVE Scanner & Host-Level `AWS_ENDPOINT_URL` Control:** Documented in Milestone 12.8.

---

## 3. Accelerated Hackathon MVP Roadmap

1. **Private S3 audio storage** (`jansignal-dev-audio-714652266520`) & **Audio Upload API**
2. **Amazon Transcribe** batch transcription
3. **Amazon Bedrock Nova Lite** (`apac.amazon.nova-lite-v1:0`) structured extraction
4. **Java validation** + existing operator verification & reconciliation integration
5. **Amazon Translate** English/Hindi (`en`/`hi`) support
6. **React + TypeScript frontend** (operator dashboard + public QR feed)
7. **AWS deployment**, documentation & hackathon submission

**Deferred Features:** Live streaming transcription, Polly, offline PWA, additional translation languages, advanced analytics, production-grade performance testing, and exhaustive cloud integration testing.

---

## 4. Readiness for Immediate S3 Integration

- `S3Client` conditional bean, `AwsServicesProperties.S3Properties` (`jansignal-dev-audio-714652266520`, `ap-south-1`), `JanSignalDeveloperAccess` S3 bucket/object permissions (`ListBucket`, `GetBucketLocation`, `PutObject`, `GetObject`), and `ApacheHttpClient` resilience settings are already implemented and ready.
- **Next step:** Authorize/provision private S3 bucket `jansignal-dev-audio-714652266520` (with Block Public Access enabled) and implement the Audio Upload API.
