# JanSignal — Frontend API Integration Reference (Milestone 18 React)

**Base URL (local):** `http://localhost:8080`  
**Auth:** Amazon Cognito Managed Login (`Authorization Code + PKCE S256`) → send `Authorization: Bearer <access_token>` (do **not** send ID token) on all `/api/v1/auth/**` and `/api/v1/operator/**` endpoints.  
**Cognito Issuer:** `https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu`  
**App Client ID:** `65fl4leuq5bi7rf1d9iuok40d8`  
**Callback:** `http://localhost:5173/auth/callback` | **Logout:** `http://localhost:5173/`  

---

## 1. Auth & Workspace Discovery
- `GET /api/v1/auth/me` — authenticated operator identity & `hasActiveMembership`
- `GET /api/v1/auth/memberships` — active memberships
- `GET /api/v1/auth/tenants` — accessible tenants
- `GET /api/v1/auth/tenants/{tenantId}/venues` — accessible venues
- `GET /api/v1/auth/tenants/{tenantId}/venues/{venueId}/permissions` — effective permissions

## 2. Audio Upload, Transcribe, Extract & Translate
- `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/audio/upload` (`multipart/form-data`, `file` field; WAV/MP3/FLAC/M4A `<= 10 MB`) → `201 Created` `{uploadId, venueId, audioFormat, contentType, fileSizeBytes, status, createdAt}`
- `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/transcriptions` (`{uploadId, languageCode: "en-IN"|"en-US"|"hi-IN"}`) → `202 Accepted`
- `GET /api/v1/operator/tenants/{tenantId}/venues/{venueId}/transcriptions/{transcriptionId}` → `200 OK` `{transcriptionId, uploadId, languageCode, status, transcript, createdAt, updatedAt, failureReason}`
- `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/extractions` (`{transcriptionId|text, domain}`) → `200 OK` `{extracted, sourceText, sourceType, transcriptionId, validationErrors, validationWarnings, operatorReviewRequired, eligibleForDraftCreation}`
- `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}/translate?targetLanguage=hi` → `200 OK`
- `GET /api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}/translations/{targetLanguage}` → `200 OK` / `404`

## 3. Announcement Lifecycle & Reconciliation
Base: `/api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements`
- `POST /` (create draft), `GET /{id}`, `GET /{id}/versions`, `GET /{id}/versions/{v}`, `PATCH /{id}/versions/{v}`
- `POST /{id}/versions` (create correction)
- `POST /{id}/versions/{v}/submit`, `/verify`, `/reject`, `/publish`, `/supersede`, `/withdraw-draft`, `/withdraw`

Reconciliation base: `/api/v1/operator/tenants/{tenantId}/venues/{venueId}/reconciliation`
- `GET /conflicts`, `GET /conflicts/{reconciliationId}`, `POST /conflicts/{reconciliationId}/resolve`

## 4. Anonymous Public Venue & QR Feed
- `GET /api/v1/public/venues/{publicVenueId}` — venue metadata (no auth required)
- `GET /api/v1/public/venues/{publicVenueId}/announcements` — authoritative published feed (no auth required)
- Frontend QR Route: `/venue/{publicVenueId}`

## 5. Error Format (RFC 9457 ProblemDetail)
```json
{
  "type": "https://jansignal.nobitech.com/problems/400",
  "title": "Validation failed",
  "status": 400,
  "detail": "One or more request values are invalid.",
  "instance": "/api/v1/..."
}
```
