# JanSignal — Milestone 8: Authentication, Authorization & Real Cognito Verification

**Status:** Complete (subject to tracked Milestone 9 engineering items)  
**Team:** NobiTech  
**Date:** 2026-12-18

---

## 1. Architecture Summary
- **Identity Provider:** Amazon Cognito User Pool (`jansignal-dev-users`, `ap-south-1_SJ8FYdUgu`, region `ap-south-1`)
- **Application Client:** `jansignal-dev-web` (public SPA client, no secret, Authorization Code + PKCE `S256`)
- **Backend Resource Server:** Spring Security OAuth2 Resource Server (`SecurityConfig`, `CognitoJwtConfig`, `CognitoSecurityProperties`), stateless `SessionCreationPolicy.STATELESS`, RS256 JWKS verification, exact issuer & `client_id` validation, `token_use=access` enforcement.
- **Trusted Actor Identity:** `AuthenticatedActorResolver` maps validated `Jwt` principals to `ActorIdentity(issuer, subject)`.
- **Authorization:** DynamoDB `OperatorMembership` (`TENANT#<tenantId>` / `OP#<issuer>#<subject>`, `GSI2PK = USER#<issuer>#<subject>`, `GSI2SK = TENANT#<tenantId>`), enforced by `VenueAuthorizationService`.
- **Workspace Discovery APIs (`/api/v1/auth/**`):**
  - `GET /api/v1/auth/me`
  - `GET /api/v1/auth/memberships`
  - `GET /api/v1/auth/tenants`
  - `GET /api/v1/auth/tenants/{tenantId}/venues`
  - `GET /api/v1/auth/tenants/{tenantId}/venues/{venueId}/permissions`
- **CORS:** Explicit origin allowlist from `CognitoSecurityProperties.allowedOrigins` (default `http://localhost:5173`), `allowCredentials(false)`, wildcard `*` rejected.

---

## 2. Development Verification Utilities (`scripts/`)
- `scripts/verify-cognito-pkce.ps1`: Local-only PKCE `S256` login verification (`http://localhost:5173/auth/callback`), in-memory token exchange, `/api/v1/auth/me`, `/api/v1/auth/memberships`, and ID-token `401` check.
- `scripts/provision-local-operator.ps1`: Conditional (`attribute_not_exists(PK)`) local DynamoDB provisioning for `ten-dev-01`, `ven-dev-rail-01` (`RAILWAY`, `PUBVENUE#dev-rail-hub`), and `OperatorMembership`.
- `scripts/verify-cognito-lifecycle.ps1`: Full real-Cognito authenticated announcement lifecycle + reconciliation + atomic supersession + public feed + negative security verification, with `-ResumeAnnouncementId` support.

---

## 3. Verified Execution Evidence
- **Automated Regression Baseline:**
  - Ordinary tests (`clean verify -DexcludedGroups=dynamodb-local`): **115 passed**, 0 failed, 0 errors, 0 skipped.
  - DynamoDB Local integration tests (`test -Dtest=*IT -Dgroups=dynamodb-local`): **22 passed**, 0 failed, 0 errors, 0 skipped.
  - **Combined Total:** **137 passed**.
- **Real Cognito End-to-End Execution:**
  - PKCE `S256` login & token exchange: **PASS**
  - `/api/v1/auth/me`: `authenticated: true`, `hasActiveMembership: true`
  - `/api/v1/auth/tenants`: 1, `/venues`: 1, `/permissions`: 14
  - Initial announcement (`afd2e461-3913-4148-87c0-95053c3b2dd3`): Created, idempotency replay verified, submitted, human-verified, published (`Platform 2`).
  - Correction Version 2 (`Platform 4`): Created, submitted, human-verified, automatically flagged as `CORRECTION_CANDIDATE` (`rec-6467b7c085fca331ab360344`), human-approved (`APPROVE_SUPERSESSION`), atomically superseded (`Version 2 PUBLISHED`, `Version 1 SUPERSEDED`), public feed updated to `Platform 4`, version history count `2`.
  - Negative checks: Missing token `401`, Cognito ID token `401`, unauthorized tenant `403`, nonexistent venue `404` (resource concealment).

---

## 4. Tracked Limitations & Milestone 9 Items
- **Development Decisions:** MFA disabled for dev; single dev account holds `OPERATOR`, `VERIFIER`, `TENANT_ADMIN` (independent operator-verifier separation not yet demonstrated); non-root AWS IAM profile configuration pending.
- **Membership Pagination:** `/api/v1/auth/memberships` is bounded to `MAX_MEMBERSHIP_PAGES = 4` (`limit = 50`).
- **Milestone 9 Engineering Items:** Authoritative `SUBJLOCK` discovery independent of GSI2 visibility, post-commit reconciliation failure recovery, concurrent reconciliation generation safeguards, conditional reconciliation persistence, cross-aggregate contradiction policy, verified fingerprint enforcement, temporal evidence validation, transaction cancellation classification, six-domain end-to-end verification, and production configuration review.
