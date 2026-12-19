# Phase 15 — Amazon Transcribe Batch Transcription Integration

**Status:** Implementation Complete; Live Transcribe Verification Pending Owner Approval  
**Date:** 2026-12-19  
**Region:** `ap-south-1` | **Job Prefix:** `jansignal-dev-` | **Supported Languages:** `en-IN`, `en-US`, `hi-IN`  

---

## 1. REST API Contract

- **Start Job:** `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/transcriptions`
  - Request: `{"uploadId": "<uploadId>", "languageCode": "en-IN"}`
  - Response: `202 Accepted` with `{transcriptionId, uploadId, languageCode, status, transcript, createdAt, updatedAt, failureReason}`
- **Poll Status / Retrieve Transcript:** `GET /api/v1/operator/tenants/{tenantId}/venues/{venueId}/transcriptions/{transcriptionId}`
  - Refreshes unfinished jobs from Amazon Transcribe (minimum 3s interval); downloads completed transcript JSON from private S3 output key (`tenants/{tenantId}/venues/{venueId}/transcriptions/{transcriptionId}.json`); parses `results.transcripts[0].transcript` via AWS SDK `JsonNodeParser`; never calls AWS for terminal jobs (`COMPLETED`/`FAILED`).

---

## 2. Durable State Management

- `TranscriptionJobItem` + `TranscriptionJobRepository` (`PK = TENANT#<tenantId>#VENUE#<venueId>`, `SK = TRANSCRIPTION#<transcriptionId>`, strongly consistent `getItem`).
- Deterministic `transcriptionId` = `tr-<sha256-16hex>` prevents duplicate job submission for the same `(tenantId, venueId, uploadId, languageCode)`.
- `TranscriptionService.getCompletedTranscriptForTenant(tenantId, venueId, transcriptionId)` provides clean input for Phase 16 Bedrock Nova Lite structured extraction.
