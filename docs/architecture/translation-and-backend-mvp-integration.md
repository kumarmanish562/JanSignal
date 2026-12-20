# Milestone 17 — Amazon Translate, Intelligent Reconciliation and Backend MVP Integration

**Status:** PASS (Backend MVP Complete; Ready for Milestone 18 React Frontend)  
**Date:** 2026-12-19  
**Region:** `ap-south-1` | **Languages:** `en`, `hi`  

---

## 1. Amazon Translate Integration

- **Module:** `com.nobitech.jansignal.translation` (`@ConditionalOnProperty("jansignal.aws.translate.enabled=true")`).
- **Version-Bound Persistence:** `AnnouncementTranslationItem` + `AnnouncementTranslationRepository` (`PK = TENANT#<t>#VENUE#<v>#ANN#<a>`, `SK = TRANS#<06d>#<lang>`, strongly consistent `getItem`). Hindi translation of v1 (`Platform 2`) is isolated from v2 (`Platform 4`).
- **Caching / Deduplication:** Reuses existing `TRANSLATED` record when `sourceFingerprint` matches for `(announcementId, versionNumber, targetLanguage)`.
- **Graceful Failure Handling:** External `SdkException` failures are sanitized via `AwsExceptionClassifier`, persisted as `UNAVAILABLE` without fabricating Hindi text, and never corrupt announcement publication or reconciliation state. Never called inside a DynamoDB transaction.
- **Endpoints:**
  - `POST /api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}/translate?targetLanguage=hi`
  - `GET /api/v1/operator/tenants/{tenantId}/venues/{venueId}/announcements/{announcementId}/versions/{version}/translations/{targetLanguage}`

---

## 2. Extraction-to-Draft Polish

- Tightened `BedrockExtractionService.SYSTEM_INSTRUCTION` to distinguish routine initial arrivals (`GENERAL`) from explicit moves/changes (`PLATFORM_CHANGE` / `GATE_CHANGE`) and explicitly extract stated locations.

---

## 3. Guarded Live Test Authorization Scope

- **Test:** `TranslateCloudIT` (`@Tag("translate-cloud")`, `@EnabledIfSystemProperty(named = "jansignal.translate.it.enabled", matches = "true")`)
- **Command:** `.\mvnw.cmd -o test "-Dtest=TranslateCloudIT" "-Dgroups=translate-cloud" "-Djansignal.translate.it.enabled=true"`
- **Scope:** 1 `TranslateText` call (`en` → `hi`, `"Train 12855 will now arrive at Platform 4."`).

---

## 4. Frontend API Reference

- See [frontend-api-integration-reference.md](../api/frontend-api-integration-reference.md) for Milestone 18 React integration.
