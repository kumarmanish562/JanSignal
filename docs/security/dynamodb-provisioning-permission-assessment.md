# Milestone 13.3 — Secure DynamoDB Provisioning Permission Assessment and Preparation

**Status:** PASS (Permissions & Commands Prepared; No IAM/Cloud Changes Applied)  
**Date:** 2026-12-19  
**Region:** `ap-south-1` | **Account:** `714652266520` | **Target Table:** `jansignal-dev-core`  

---

## 1. Existing Runtime Permissions (`JanSignalDeveloperAccess`)

`JanSignalDeveloperAccess` already grants runtime operations (`GetItem`, `PutItem`, `UpdateItem`, `DeleteItem`, `ConditionCheckItem`, `Query`, `BatchGetItem`, `BatchWriteItem`, `DescribeTable`) on `jansignal-dev-core` and `jansignal-dev-core/index/*`. Administrative provisioning permissions (`CreateTable`, `TagResource`) are intentionally separated.

---

## 2. Recommended Provisioning Identity

Create a separate, temporary/scoped IAM Identity Center permission set **`JanSignalDynamoDbProvisioner`** (assigned to `jansignal-dev` only for table provisioning, or invoked via a dedicated SSO profile `jansignal-provisioner`), rather than adding `CreateTable` permanently to `JanSignalDeveloperAccess`.

---

## 3. Proposed Least-Privilege Provisioning IAM Policy JSON

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "ProvisionAndVerifyJanSignalDevCoreTable",
      "Effect": "Allow",
      "Action": [
        "dynamodb:CreateTable",
        "dynamodb:TagResource",
        "dynamodb:DescribeTable",
        "dynamodb:DescribeTimeToLive",
        "dynamodb:DescribeContinuousBackups",
        "dynamodb:ListTagsOfResource"
      ],
      "Resource": "arn:aws:dynamodb:ap-south-1:714652266520:table/jansignal-dev-core"
    }
  ]
}
```

---

## 4. AWS Console & CLI Setup Instructions

1. **IAM Identity Center Console (`ap-south-1`):** Permission sets -> Create permission set -> Custom permission set -> Name `JanSignalDynamoDbProvisioner` -> Inline policy -> Paste JSON above -> Assign to user `jansignal-dev` on account `714652266520`.
2. **CLI Profile (`jansignal-provisioner`):**
   ```powershell
   aws configure sso --profile jansignal-provisioner
   aws sso login --profile jansignal-provisioner
   aws sts get-caller-identity --profile jansignal-provisioner
   ```

---

## 5. Future Provisioning & Verification Commands (Do Not Execute Yet)

```powershell
aws dynamodb create-table --cli-input-json file://infrastructure/dynamodb/jansignal-dev-core.json --region ap-south-1 --profile jansignal-provisioner
aws dynamodb wait table-exists --table-name jansignal-dev-core --region ap-south-1 --profile jansignal-provisioner
aws dynamodb describe-table --table-name jansignal-dev-core --region ap-south-1 --profile jansignal-provisioner
aws dynamodb describe-time-to-live --table-name jansignal-dev-core --region ap-south-1 --profile jansignal-provisioner
aws dynamodb describe-continuous-backups --table-name jansignal-dev-core --region ap-south-1 --profile jansignal-provisioner
aws dynamodb list-tags-of-resource --resource-arn arn:aws:dynamodb:ap-south-1:714652266520:table/jansignal-dev-core --region ap-south-1 --profile jansignal-provisioner
```
