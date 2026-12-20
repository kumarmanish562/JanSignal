# Milestone 14 — Private Amazon S3 and Secure Audio Upload API

**Status:** PASS (Cloud Bucket Provisioned, Live Upload Verified & Durable DynamoDB Persistence Added)  
**Date:** 2026-12-19  
**Bucket:** `jansignal-dev-audio-714652266520` (`ap-south-1`, Block Public Access ON, Bucket Owner Enforced, ACLs Disabled, SSE-S3, Versioning Disabled, HTTPS-only Policy, 7-day Lifecycle Expiration)  

---

## 1. Live S3 Verification (Milestone 14.2)

- **CLI Verification:** `aws s3api get-bucket-location --bucket jansignal-dev-audio-714652266520 --profile jansignal-dev --region ap-south-1` -> `{"LocationConstraint": "ap-south-1"}`.
- **Java SDK Upload & Read Verification:**
  - Command: `.\mvnw.cmd -o test "-Dtest=S3CloudUploadIT" "-Dgroups=s3-cloud" "-Djansignal.s3.it.enabled=true"`
  - Result: `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` — **BUILD SUCCESS** (`4.956s`).
  - Synthetic WAV header uploaded under `tenants/cloud-it/venues/ven-it/audio/<uuid>.wav` and read back byte-for-byte via `getObjectAsBytes`. Object expires automatically via the 7-day lifecycle rule (`DeleteObject` not granted).

---

## 2. AudioUploadRecord Persistence

- Added single-table DynamoDB persistence: `AudioUploadItem` + `AudioUploadRepository` (`PK = TENANT#<tenantId>#VENUE#<venueId>`, `SK = AUDIO#<uploadId>`, strongly consistent `getItem`).
- `AudioUploadService` uses `ObjectProvider<AudioUploadRepository>` when DynamoDB is enabled, with in-memory `ConcurrentHashMap` fallback for pure unit tests.

---

## 3. Audio Upload API Contract

- **Endpoint:** `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/audio/upload` (`multipart/form-data`, field `file`)
- **Auth:** Cognito RS256 Bearer JWT + `VenueAuthorizationService.authorizeVenueAccess(...)`
- **Validation:** WAV, MP3, FLAC, M4A; non-empty; `<= 10 MB`; safe filename; MIME + magic-byte signature validation.
- **Response (`201 Created`):** `{uploadId, venueId, audioFormat, contentType, fileSizeBytes, status, createdAt}` (bucket name and raw S3 object key remain server-side).
- **Transcribe Readiness:** `AudioUploadService.findByUploadIdForTenant(tenantId, venueId, uploadId)` resolves durable `AudioUploadRecord` for Milestone 15 batch transcription.
