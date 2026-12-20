# Milestone 11.2 — Secure AWS Development Identity and Least-Privilege Access Configuration

**Status:** PASS (Finalized 2026-12-18)  
**Region:** `ap-south-1`  
**Identity:** `arn:aws:sts::714652266520:assumed-role/AWSReservedSSO_JanSignalDeveloperAccess_6879ef0414b59cf9/jansignal-dev`  
**Permission Set:** `JanSignalDeveloperAccess` (4-hour session duration)  

---

## 1. Verified Identity & Configuration Results

- **IAM Identity Center:** Enabled in `ap-south-1`
- **Development Identity:** `jansignal-dev`
- **MFA:** Enabled and verified
- **Permission Set:** `JanSignalDeveloperAccess`
- **Session Duration:** 4 hours
- **Custom Inline IAM Policy:** Applied and successfully provisioned
- **AWS CLI Profile:** `jansignal-dev`
- **Credential Source:** Temporary SSO credentials
- **STS Authentication:** Successful (`aws sts get-caller-identity --profile jansignal-dev`)

---

## 2. Verified API Operations vs. Untested Service Functionality

### Verified API Operations (Executed & Confirmed)
| Service | Operation | Observed Result | Interpretation |
| :--- | :--- | :--- | :--- |
| **STS** | `GetCallerIdentity` | Successful | `jansignal-dev` SSO session active and non-root |
| **DynamoDB** | `DescribeTable` | `ResourceNotFoundException` | Authorized; `jansignal-dev-core` not yet provisioned |
| **S3** | `GetBucketLocation` | `NoSuchBucket` | Authorized; `jansignal-dev-audio-714652266520` not yet provisioned |
| **Transcribe** | `GetTranscriptionJob` | `BadRequestException` | Authorized; requested test job does not exist |
| **Bedrock** | `GetInferenceProfile` | Successful | `apac.amazon.nova-lite-v1:0` (Amazon Nova Lite); all 6 destination regions verified via AWS CLI |
| **Bedrock** | `InvokeModel` | Malformed payload rejected | Initial malformed payload rejected |
| **Bedrock** | `Converse` | Returned `SUCCESS` | Inference authorized and operational |
| **Translate** | `TranslateText` | Successful (`en` -> `hi`) | Translation authorized; Windows CLI Hindi output encoding issue documented |

### Remaining Functional Tests (Untested Service Functionality)
- **DynamoDB transactions:** `TransactWriteItems` / `TransactGetItems` (including `dynamodb:ConditionCheckItem`) once `jansignal-dev-core` is provisioned.
- **S3 object access:** `PutObject` / `GetObject` once `jansignal-dev-audio-714652266520` is provisioned.
- **Transcribe:** Live streaming (`StartStreamTranscription`) and batch (`StartTranscriptionJob`) transcription.
- **Hindi Unicode handling:** End-to-end UTF-8 / Devanagari handling in application code (distinct from Windows CLI console encoding).

---

## 3. Final Applied `JanSignalDeveloperAccess` Inline IAM Policy

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "DynamoDbDevCoreTableAndIndexes",
      "Effect": "Allow",
      "Action": [
        "dynamodb:GetItem",
        "dynamodb:PutItem",
        "dynamodb:UpdateItem",
        "dynamodb:DeleteItem",
        "dynamodb:ConditionCheckItem",
        "dynamodb:Query",
        "dynamodb:BatchGetItem",
        "dynamodb:BatchWriteItem",
        "dynamodb:DescribeTable"
      ],
      "Resource": [
        "arn:aws:dynamodb:ap-south-1:714652266520:table/jansignal-dev-core",
        "arn:aws:dynamodb:ap-south-1:714652266520:table/jansignal-dev-core/index/*"
      ]
    },
    {
      "Sid": "S3DevAudioBucketLevel",
      "Effect": "Allow",
      "Action": [
        "s3:ListBucket",
        "s3:GetBucketLocation"
      ],
      "Resource": "arn:aws:s3:::jansignal-dev-audio-714652266520"
    },
    {
      "Sid": "S3DevAudioObjectLevel",
      "Effect": "Allow",
      "Action": [
        "s3:PutObject",
        "s3:GetObject"
      ],
      "Resource": "arn:aws:s3:::jansignal-dev-audio-714652266520/*"
    },
    {
      "Sid": "TranscribeBatchStartWithOutputBucket",
      "Effect": "Allow",
      "Action": "transcribe:StartTranscriptionJob",
      "Resource": "*",
      "Condition": {
        "StringEquals": {
          "aws:RequestedRegion": "ap-south-1",
          "transcribe:OutputBucketName": "jansignal-dev-audio-714652266520"
        }
      }
    },
    {
      "Sid": "TranscribeBatchReadAndStreaming",
      "Effect": "Allow",
      "Action": [
        "transcribe:GetTranscriptionJob",
        "transcribe:StartStreamTranscription"
      ],
      "Resource": "*",
      "Condition": {
        "StringEquals": {
          "aws:RequestedRegion": "ap-south-1"
        }
      }
    },
    {
      "Sid": "TranslateTextRegional",
      "Effect": "Allow",
      "Action": "translate:TranslateText",
      "Resource": "*",
      "Condition": {
        "StringEquals": {
          "aws:RequestedRegion": "ap-south-1"
        }
      }
    },
    {
      "Sid": "BedrockNovaLiteInferenceProfile",
      "Effect": "Allow",
      "Action": [
        "bedrock:GetInferenceProfile",
        "bedrock:InvokeModel"
      ],
      "Resource": "arn:aws:bedrock:ap-south-1:714652266520:inference-profile/apac.amazon.nova-lite-v1:0"
    },
    {
      "Sid": "BedrockNovaLiteFoundationModelsViaInferenceProfile",
      "Effect": "Allow",
      "Action": "bedrock:InvokeModel",
      "Resource": [
        "arn:aws:bedrock:ap-south-1::foundation-model/amazon.nova-lite-v1:0",
        "arn:aws:bedrock:ap-northeast-1::foundation-model/amazon.nova-lite-v1:0",
        "arn:aws:bedrock:ap-southeast-1::foundation-model/amazon.nova-lite-v1:0"
      ],
      "Condition": {
        "StringLike": {
          "bedrock:InferenceProfileArn": "arn:aws:bedrock:ap-south-1:714652266520:inference-profile/apac.amazon.nova-lite-v1:0"
        }
      }
    }
  ]
}
```

---

## 4. Non-Blocking Tooling Note

- **Optional AWS MCP `WinError 2`:** Recorded as a non-blocking tooling issue with an unverified underlying cause. Standard AWS CLI (`--profile jansignal-dev`) and AWS SDK v2 operate normally.
