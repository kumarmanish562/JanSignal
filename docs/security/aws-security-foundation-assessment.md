# JanSignal — Milestone 11.1: AWS Account, IAM & Cloud Security Foundation Assessment

**Date:** 2026-12-18  
**Region:** `ap-south-1` (Mumbai)  
**Mode:** Read-Only Assessment (No AWS resources or IAM policies modified)

---

## 1. Local Development Environment
- **Java:** Amazon Corretto `21.0.13.1` LTS
- **AWS CLI:** `aws-cli/2.44.2`
- **Docker:** `29.9.3` (`jansignal-dynamodb-local` running on `127.0.0.1:8000`)
- **Git:** `2.56.1.windows.2`

## 2. AWS Caller Identity & Credential Assessment
- **Configured Profiles:** `default`, `personal`, `jansignal-dev`
- **Verified SSO Identity (`--profile jansignal-dev`):** `arn:aws:sts::****:assumed-role/AWSReservedSSO_JanSignalDeveloperAccess_.../jansignal-dev` (non-root temporary SSO credentials, `ap-south-1`).
- **Root Security:** Root MFA enabled, zero root access keys, zero root security recommendations.
- **IAM Identity Center:** Single-Region instance in `ap-south-1`, user `jansignal-dev` with MFA, permission set `JanSignalDeveloperAccess`.
- **Cognito Status:** Existing User Pool `ap-south-1_SJ8FYdUgu` (`jansignal-dev-users`, client `jansignal-dev-web`) remains unchanged and verified. MFA disabled for development.

## 3. AWS Service & Regional Compatibility (`ap-south-1`)
- **Core:** S3, DynamoDB, Cognito, EC2, CloudWatch — available in `ap-south-1`.
- **AI / Speech:** Amazon Transcribe (Batch & Streaming: `en-IN`, `hi-IN`, PCM/FLAC/OGG-Opus), Amazon Bedrock Runtime (structured JSON output; model access must be enabled in console), Amazon Translate (`en`, `hi`, `bn`, `mr`, `ta`), Amazon Polly — verify specific Bedrock model IDs in `ap-south-1` before Milestone 11.4.

## 4. Proposed Least-Privilege IAM Architecture
- **Development Identity:** Non-root temporary credentials (`jansignal-dev` via IAM Identity Center or `sts:AssumeRole`), never root.
- **Runtime Identity:** EC2 Instance Role (`jansignal-ec2-runtime-role`) with scoped permissions:
  - `dynamodb:*` scoped to `arn:aws:dynamodb:ap-south-1:<acct>:table/jansignal-*-core` (+ `/index/*`)
  - `s3:PutObject`, `s3:GetObject`, `s3:DeleteObject` scoped to `arn:aws:s3:::jansignal-*-audio/*`
  - `transcribe:StartStreamTranscription`, `transcribe:StartTranscriptionJob`, `transcribe:GetTranscriptionJob`
  - `bedrock:InvokeModel` scoped to approved model ARNs
  - `translate:TranslateText`, `polly:SynthesizeSpeech`
- **Resource Tags:** `Project=JanSignal`, `Team=NobiTech`, `Environment=dev`, `ManagedBy=JanSignal`.

## 5. Status & Next Step
- **Milestone 11.1 Verdict:** **PASS** — Non-root SSO development identity verified, root security confirmed, `ap-south-1` service compatibility and least-privilege IAM architecture documented.
- **Next Step:** **Milestone 11.2 — Apply Least-Privilege Inline Policy to `JanSignalDeveloperAccess`**.
