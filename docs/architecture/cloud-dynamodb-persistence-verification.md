# Milestone 13.7 — Cloud DynamoDB CRUD, Query, Transaction and Persistence Verification

**Status:** CONDITIONAL PASS (CRUD, Base-Table Query, Conditional Writes, Transactions & Rollback Verified; GSI Queries & Repository Workflow Pending Milestone 13.8)  
**Date:** 2026-12-19  
**Target Table:** `jansignal-dev-core` (`ap-south-1`, `jansignal-dev`)  

---

## 1. Authorized Cloud Execution Results (Milestone 13.7.1)

- **Command:** `.\mvnw.cmd -o test "-Dtest=DynamoDbCloudPersistenceIT" "-Dgroups=dynamodb-cloud"`
- **Result:** `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS** (8.889s test time).
- **Verified Operations:**
  - `PutItem` + `GetItem` (strongly consistent)
  - `UpdateItem` + `ConditionalCheckFailedException` on stale `version`
  - Base-table `Query` (`PK = :pk AND begins_with(SK, :prefix)`, consistent read)
  - `TransactWriteItems` atomic multi-item commit + `TransactionCanceledException` atomic rollback (`GetItem` confirmed rolled-back item absent)
  - `finally` `DeleteItem` cleanup of all synthetic `TENANT#cloud-it-<runId>` items.
- **Estimated Consumption:** ~11 WRUs (Put, Update, failed Update, 2-item TransactWrite, failed TransactWrite, 3 Deletes) and ~3 RRUs (2 consistent GetItems, 1 consistent Query).

---

## 2. Regression Results

- **Ordinary regression (`.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso,dynamodb-cloud"`):** `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**.
- **DynamoDB Local integration:** `35/35` passed.
- **Remaining Limitations:** GSI1/GSI2 queries and JanSignal repository/domain workflow (`Train 12855` Platform 2 -> Platform 4) remain for Milestone 13.8.
