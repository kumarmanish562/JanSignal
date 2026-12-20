# Milestone 12.3 — Secure AWS Credential Provider Integration and Java SDK Authentication Verification

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1`  
**Spring Boot:** `4.2.0`  
**AWS SDK BOM:** `2.30.38`  

---

## 1. Credential-Provider Architecture

`AwsCredentialsConfig` (`com.nobitech.jansignal.config.aws`) exposes a Spring-managed `AwsCredentialsProvider` bean with `@PreDestroy` cleanup (`SdkAutoCloseable.close()`):

- **`LOCAL`:** `StaticCredentialsProvider` with DynamoDB Local dummy credentials (`jansignallocalkey` / `jansignallocalsecret`). Never resolves real AWS credentials or requires SSO.
- **`DEVELOPMENT`:** `ProfileCredentialsProvider` explicitly bound to `jansignal.aws.profile` (`jansignal-dev`). Rejects blank, `default`, or `personal` profiles. Uses `sso` and `ssooidc` modules for IAM Identity Center temporary credential refresh.
- **`PRODUCTION`:** `InstanceProfileCredentialsProvider` for EC2 runtime role credentials. Never reads dev profiles or static keys. *(Unverified until EC2 deployment testing.)*

---

## 2. DynamoDB Integration

`DynamoDbConfig` injects `ObjectProvider<AwsCredentialsProvider>`:
- `LOCAL` mode continues using `StaticCredentialsProvider` and `http://127.0.0.1:8000`.
- `CLOUD` mode uses the Spring-managed `AwsCredentialsProvider` (falling back to `DefaultCredentialsProvider.create()` only in sliced tests where `AwsCredentialsConfig` is not loaded).

---

## 3. SSO Renewal Instructions

If the `jansignal-dev` SSO session expires:

```powershell
aws sso login --profile jansignal-dev
```

---

## 4. Verification Results

- **Opt-in Java SDK STS Verification (`.\mvnw.cmd -o test -Dtest=AwsStsAuthenticationIT`):**
  - `Verified Java SDK STS Identity ARN: arn:aws:sts::714652266520:assumed-role/AWSReservedSSO_JanSignalDeveloperAccess_6879ef0414b59cf9/jansignal-dev`
  - `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS**
- **Ordinary Regression (`.\mvnw.cmd -o clean verify "-DexcludedGroups=dynamodb-local,aws-sso"`):**
  - `Tests run: 139, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS** (134 existing + 5 new `AwsCredentialsConfigTests`)
