# JanSignal — Milestone 9 Backend Acceptance Report

**Team:** NobiTech  
**Date:** 2026-12-18  
**Verdict:** **CONDITIONAL PASS** (Core backend, 6-domain lifecycle, Cognito auth, durable outbox, worker leasing, and concurrency verified; `DynamoDbLocalConnectivityIT` `describeTable` timeout during full 35-test `*IT` run tracked).

---

## 1. Regression Results (2026-12-18)
- **Ordinary Test Suite** (`clean verify -DexcludedGroups=dynamodb-local`):
  - **125 passed**, 0 failures, 0 errors, 0 skipped (`BUILD SUCCESS`).
- **DynamoDB Local Integration Suite** (`test -Dtest=*IT -Dgroups=dynamodb-local`):
  - **35 executed**, **34 passed**, 0 failures, **1 error** (`DynamoDbLocalConnectivityIT` `describeTable` `ApiCallTimeoutException: 15000ms` during full-suite run; passes `1/1` standalone).
- **Combined Inventory:** 160 tests (159 passing in full run).

---

## 2. Milestone 9 Capabilities Verified
- **9.1 Authoritative Candidate Discovery:** `CandidateDiscoveryService` uses `SubjectLockRepository.findLock` (strongly consistent) independently of `GSI2`.
- **9.2 Transactional Concurrency:** `TransactionalConcurrencyIT` (3/3) verifies concurrent draft edits, concurrent correction creation, and competing subject ownership.
- **9.3 / 9.4 Durable Outbox & Worker Leasing:** Atomic `ReconciliationWorkItem` creation in `AnnouncementTransactionRepository.verifyVersion`, `ReconciliationWorkRecoveryService`, sparse `GSI1` (`RECONWORK#DUE`) discovery, `@Scheduled` `ReconciliationWorkScheduler`, `tryClaimWork` + `updateWithClaim` fencing, `RetryBackoffPolicy`, and `FAILED_TERMINAL` exhaustion.
- **9.5 Cross-Aggregate Ownership:** `CrossAggregateReconciliationIT` verifies competing aggregates cannot publish (`BusinessConflictException`).
- **9.6 Six-Domain Universal Lifecycle:** `UniversalDomainLifecycleIT` (6/6) verifies `RAILWAY`, `AIRPORT`, `HOSPITAL`, `UNIVERSITY`, `WEDDING`, and `FESTIVAL`.
- **9.7–9.9 Security, Pagination & Exception Classification:** `ApiSecurityHardeningTests`, `PaginationCompletenessIT`, and `ExceptionClassificationTests` (`SdkException` → `503 INFRASTRUCTURE_UNAVAILABLE`).

---

## 3. Release Readiness Classification
- **A. Core Backend Functional Readiness:** PASS
- **B. Core Backend Automated Regression Readiness:** CONDITIONAL PASS (`34/35` `*IT` due to `DynamoDbLocalConnectivityIT` `describeTable` timeout in full suite)
- **C. Core Backend Security Readiness:** PASS (subject to production ingress rate limiting & MFA enablement)
- **D. Durable Processing Readiness:** PASS
- **E. AWS AI Integration Readiness:** READY (Milestone 10+)
- **F. Full Production Deployment Readiness:** PENDING (AWS S3, Transcribe, Bedrock, Translate, Frontend, CloudWatch, IAM)
