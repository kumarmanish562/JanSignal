# Milestone 13.2 — Cloud DynamoDB Table Design, Security Configuration and Cost Assessment

**Status:** PASS (Design & Specification Ready; Not Provisioned)  
**Date:** 2026-12-19  
**Table:** `jansignal-dev-core` | **Region:** `ap-south-1` (Mumbai) | **Billing Mode:** `PAY_PER_REQUEST` | **Table Class:** `STANDARD`  

---

## 1. Design Decisions

- **Billing Mode (`PAY_PER_REQUEST`):** Chosen over Provisioned/Auto-Scaling for a solo-developer hackathon with low idle usage, bursty demo traffic, and zero capacity-planning overhead.
- **Table Class (`STANDARD`):** Chosen over `STANDARD_INFREQUENT_ACCESS` because the development table is small (<1 GB) and actively queried.
- **Encryption:** AWS-owned encryption key (default, \$0 KMS key management cost, zero extra IAM/KMS complexity).
- **Backup & Deletion Protection:** PITR deferred for dev (enable in production); `DeletionProtectionEnabled: false` for dev cleanup flexibility (`true` recommended for prod).
- **TTL:** Kept `DISABLED` initially; application-level `expiresAt` filtering excludes expired announcements from public feeds while preserving audit/version history.
- **Deferred Features:** DynamoDB Streams, Global Tables, DAX, S3 Import/Export, additional GSIs, and CMKs are deferred.

---

## 2. Mumbai (`ap-south-1`) On-Demand Cost Model

- **Source:** Official [Amazon DynamoDB Pricing](https://aws.amazon.com/dynamodb/pricing/) (`ap-south-1`, verified 2026-12-19).
- **Unit Mechanics:**
  - Eventually consistent read (<=4 KB): `0.5` RRU; Strongly consistent read (<=4 KB): `1` RRU; Transactional read (<=4 KB): `2` RRUs.
  - Standard write (<=1 KB): `1` WRU; Transactional write (<=1 KB): `2` WRUs (plus 1–2x GSI write amplification when `GSI1PK`/`GSI2PK` attributes are present).
- **Estimated Monthly Scenarios (Standard on-demand, excluding Free Tier):**
  1. **Low Dev (10k reads, 5k writes, 100 MB):** ~7.5k RRUs, ~10k WRUs -> **< \$0.10/month**.
  2. **Hackathon Demo (100k reads, 25k writes, 500 MB):** ~75k RRUs, ~50k WRUs -> **< \$0.30/month**.
  3. **Higher Demo (1M reads, 250k writes, 1 GB):** ~750k RRUs, ~500k WRUs -> **~ \$1.00–\$1.50/month**.

---

## 3. Provisioning & IAM

- **Specification File:** `infrastructure/dynamodb/jansignal-dev-core.json`
- **Minimum Administrative Provisioning Permissions (separate from runtime):** `dynamodb:CreateTable`, `dynamodb:TagResource`, `dynamodb:DescribeTable` on `arn:aws:dynamodb:ap-south-1:714652266520:table/jansignal-dev-core`.
- **Future AWS CLI Command (Do Not Execute Yet):**
  ```powershell
  aws dynamodb create-table --cli-input-json file://infrastructure/dynamodb/jansignal-dev-core.json --region ap-south-1 --profile <AUTHORIZED_ADMIN_PROFILE>
  ```
- **AWS Console Alternative:** DynamoDB -> Create table -> Name `jansignal-dev-core`, Partition key `PK` (String), Sort key `SK` (String) -> Customize settings -> Standard, On-demand, AWS-owned key -> Add `GSI1` & `GSI2` with `INCLUDE` projections -> Add 6 tags -> Create table.
