# Milestone 12.5 — AWS Environment Isolation Verification, Configuration Safety and Security Hardening

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Environment Isolation Rules

- **Conflicting Spring Profiles (`AwsEnvironmentIsolationValidator`):** Rejects startup if more than one of `local`, `development`, `production` is active simultaneously. Unrelated profiles (e.g., `observability`) are permitted.
- **Connection Mode & Environment Alignment:**
  - `LOCAL` AWS environment rejects `DynamoDB CLOUD` mode and rejects enabling any real AWS AI/storage service.
  - `DEVELOPMENT` and `PRODUCTION` AWS environments reject `DynamoDB LOCAL` mode.
- **Endpoint Override Safety:**
  - `DynamoDbProperties` permits `endpoint` only in `LOCAL` mode and only for loopback hosts (`localhost`, `127.0.0.1`, `::1`).
  - `CLOUD` mode rejects any `jansignal.dynamodb.endpoint` override.
  - *Note:* SDK-level environment/shared-config endpoint overrides (`AWS_ENDPOINT_URL`) are outside Spring property binding and must be controlled at the host/container environment level.
- **Resource & Profile Isolation:**
  - `PRODUCTION` rejects any `jansignal.aws.profile` and rejects `jansignal-dev*` / `jansignal-local*` resource names.
  - `DEVELOPMENT` rejects `jansignal-prod*` / `jansignal-local*` resource names and rejects `default` / `personal` profiles.

---

## 2. Regression Results

- `.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`:
  - `Tests run: 150, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS** (143 existing + 7 new `AwsEnvironmentIsolationTests`).
- EC2 `InstanceProfileCredentialsProvider` remains unverified until EC2 deployment testing.
