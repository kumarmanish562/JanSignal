# Milestone 13.6 — Spring Boot Cloud DynamoDB Connectivity and Java SDK Verification

**Status:** PASS (Read-Only Cloud Connectivity Verified)  
**Date:** 2026-12-19  
**Table:** `jansignal-dev-core` (`ap-south-1`, `ACTIVE`)  
**Runtime Identity:** `jansignal-dev` (`JanSignalDeveloperAccess` only; `JanSignalDynamoDbProvisioner` removed)  

---

## 1. Cloud Infrastructure & Provisioning Evidence (Milestones 13.4–13.5)

- **Table:** `jansignal-dev-core` (`ap-south-1`, `ACTIVE`, `PAY_PER_REQUEST`, `STANDARD`, AWS-owned encryption key, TTL `DISABLED`, PITR `DISABLED`, `DeletionProtectionEnabled: false`, 6 tags verified, initial item count `0`).
- **Keys & GSIs:** `PK` (S), `SK` (S); `GSI1` (`ACTIVE`, `GSI1PK`/`GSI1SK`, `INCLUDE` 15 attributes); `GSI2` (`ACTIVE`, `GSI2PK`/`GSI2SK`, `INCLUDE` 6 attributes).

---

## 2. Java SDK Cloud Connectivity Verification (`DynamoDbCloudConnectivityIT`)

- **Profile:** `development` (`@Tag("dynamodb-cloud")`, opt-in only)
- **Credential Provider:** `ProfileCredentialsProvider` (`jansignal-dev`)
- **Command:** `.\mvnw.cmd -o test "-Dtest=DynamoDbCloudConnectivityIT" "-Dgroups=dynamodb-cloud"`
- **Result:** `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**

---

## 3. Regression Results

- **Ordinary regression (`.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso,dynamodb-cloud"`):** `Tests run: 155, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**.
- **DynamoDB Local integration:** `35/35` passed (no main source code modified).
- **Limitation:** Cloud CRUD and transaction persistence (`PutItem`, `TransactWriteItems`) are deferred to Milestone 13.7.
