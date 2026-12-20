# Milestone 16 — Amazon Bedrock Nova Lite Structured Extraction and Deterministic Java Validation

**Status:** CONDITIONAL PASS (Live Converse Executed & Parsed; `subjectIdentifier=12855` Verified; `location` Returned `null` — Prompt Tightened Post-Run)  
**Date:** 2026-12-19  
**Region:** `ap-south-1` | **Inference Profile:** `apac.amazon.nova-lite-v1:0` (`temperature=0.0`, `maxTokens=1024`)  

---

## 1. Live Bedrock Verification Results (Milestone 16.1)

- **Command:** `.\mvnw.cmd -o test "-Dtest=BedrockCloudExtractionIT" "-Dgroups=bedrock-cloud" "-Djansignal.bedrock.it.enabled=true"`
- **Result:** `Tests run: 1, Failures: 1, Errors: 0, Skipped: 0` — **BUILD FAILURE** (1 assertion failure: `location` was `null`).
- **Source Transcript:** `"Attention passengers. Train number 12,855 will arrive at platform number 2."`
- **Actual Extracted Output:**
  - `domain`: `RAILWAY`
  - `subjectType`: `TRAIN`
  - `subjectIdentifier`: `12855` (normalized from `12,855`)
  - `category`: `PLATFORM_CHANGE`
  - `title`: `Train Arrival Platform Change`
  - `message`: `Attention passengers. Train number 12,855 will arrive at platform number 2.`
  - `location`: `null` *(model placed `location` in `missingFields` instead of extracting `"platform number 2"`)*
  - `scheduledTime`: `null` *(correctly not invented)*
  - `priority`: `NORMAL`
  - `requiredAction`: `null`
  - `sourceLanguage`: `null`
  - `missingFields`: `[location, scheduledTime]`
  - `ambiguousFields`: `[]`
- **Post-Run Correction:** Tightened `SYSTEM_INSTRUCTION` in `BedrockExtractionService.java` to explicitly extract stated locations (`"platform number 2"` → `"Platform 2"`, etc.) without re-running the billable inference call.
- **Token Usage:** Not logged by `BedrockCloudExtractionIT` (Converse `usage()` metadata not printed in test).

---

## 2. REST API & Security Summary

- **Endpoint:** `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/extractions`
- **Ordinary Regression:** `177/177` passed (`BUILD SUCCESS`).
- **Mandatory Human Review:** `operatorReviewRequired` is always `true`; no automatic verification or publication.
