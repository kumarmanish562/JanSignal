# JanSignal — Authentication and Authorization Architecture (Milestone 8, Step 8.1)

## 1. Security Objectives
- Delegate operator identity, password management, MFA, and JWT issuance to **Amazon Cognito User Pools**.
- Keep **public announcement access completely anonymous** (no registration or login required for passengers, patients, students, or event attendees).
- Enforce **multi-tenant, venue-scoped, role-based authorization** in the JanSignal backend (`VenueAuthorizationService` + `AnnouncementTransactionRepository` DynamoDB transactions).
- Never trust caller-supplied `tenantId`, `venueId`, or email/display-name claims as authorization.

## 2. Existing Implementation Assessment
- **Framework:** Spring Boot `4.2.0` (Java 21), `spring-boot-starter-security`, `spring-boot-starter-oauth2-resource-server`.
- **`SecurityConfig.java`:**
  - `cognitoJwtSecurity` (`@Order(1)`, active when `spring.security.oauth2.resourceserver.jwt.issuer-uri` is set): enables OAuth2 Resource Server JWT validation, permits anonymous `GET` only on `/actuator/health/**`, `/api/v1/public/venues/*`, `/api/v1/public/venues/*/announcements`, `/api/v1/public/venues/*/announcements/*`, and optionally Swagger/OpenAPI when `jansignal.openapi.public-docs-enabled=true`.
  - `failClosedSecurity` (`@Order(2)`, default when `issuer-uri` is missing): fails closed with `401` for all non-public routes.
- **`AuthenticatedActorResolver.java`:** Extracts `ActorIdentity(issuer, subject)` from `Jwt` (`iss` + `sub`).
- **`VenueAuthorizationService.java` & `AnnouncementTransactionRepository.java`:** Authoritative DynamoDB `OperatorMembershipItem` lookup (`ACTIVE` status, role check, explicit `venueIds` membership, `membershipRevision` optimistic check).

## 3. Amazon Cognito Architecture
- **User Pool:** Single multi-tenant Cognito User Pool for JanSignal operators, verifiers, and tenant admins.
- **App Client:** Public SPA client (no client secret — React/Vite frontend cannot keep secrets confidential).
- **OAuth2 Flow:** Authorization Code Flow with **PKCE (S256)** via Cognito Managed Login.
- **No Identity Pool:** Not required; S3 and AWS AI services remain behind backend authorization boundaries.

## 4. Authentication Sequence
1. Operator opens JanSignal React app -> redirected to Cognito Managed Login (PKCE).
2. Cognito authenticates operator and redirects to approved callback URL with authorization code.
3. Frontend exchanges code + PKCE verifier for Cognito tokens (`access_token`, `id_token`, `refresh_token`).
4. Frontend sends `Authorization: Bearer <access_token>` to JanSignal backend.
5. Spring Security `JwtDecoder` validates signature (JWKS), `iss`, `exp`, `nbf`, `token_use=access`, and `client_id`.
6. `AuthenticatedActorResolver` maps `(iss, sub)` -> `ActorIdentity`.
7. `VenueAuthorizationService` loads `OperatorMembershipItem` from DynamoDB and enforces `ACTIVE` status, role, and explicit `venueIds`.
8. `AnnouncementTransactionRepository` re-verifies membership, role, `venueIds`, and `membershipRevision` inside the DynamoDB transaction.

## 5. Trusted Identity Model
- **Permanent Key:** `(issuer, subject)` in `ActorIdentity`.
- Email addresses, usernames, and display names are **never** used as authorization keys.
- Different issuers are never merged.

## 6. JWT Validation Contract
| Check | Requirement |
| :--- | :--- |
| Signature | RS256 via Cognito JWKS (`/.well-known/jwks.json`) with automatic key rotation |
| Issuer (`iss`) | Must exactly match configured `https://cognito-idp.<region>.amazonaws.com/<userPoolId>` |
| Expiration (`exp` / `nbf`) | Reject expired or not-yet-valid tokens |
| Token Use (`token_use`) | Must equal `"access"` (reject ID tokens on operator APIs) |
| Client Binding (`client_id`) | Must match configured `jansignal.security.cognito.client-id` |
| Subject (`sub`) | Must be non-blank |

## 7. Role-Permission Matrix
| Operation | PUBLIC | OPERATOR | VERIFIER | TENANT_ADMIN |
| :--- | :---: | :---: | :---: | :---: |
| Public venue / feed / detail (`GET`) | ✅ | ✅ | ✅ | ✅ |
| Create / Edit / Submit / Withdraw Draft | ❌ | ✅ | Role-dependent | Role-dependent |
| Verify / Reject / Publish | ❌ | ❌ | ✅ | Role-dependent |
| Conflict Queue / Resolve / Supersede | ❌ | ❌ | ✅ | Role-dependent |
| Withdraw Published | ❌ | ❌ | ✅ | ✅ (venue-scoped) |
| Manage Memberships (Planned) | ❌ | ❌ | ❌ | ✅ |

## 8. Tenant, Venue & Transactional Authorization
- Path `tenantId` and `venueId` are **never** trusted as authorization.
- `venueIds` on `OperatorMembershipItem` must explicitly contain `venueId` (missing/empty `venueIds` denies access).
- Every guarded mutation transaction (`AnnouncementTransactionRepository`) includes a `ConditionCheck` on `OperatorMembershipItem` (`status = ACTIVE`, `membershipRevision`, `contains(venueIds, :venueId)`).

## 9. Public Access Boundary
- Only `GET /api/v1/public/venues/{qrSlug}`, `/announcements`, and `/announcements/{announcementId}` are anonymous.
- Responses use allowlisted public DTOs (`PublicVenueResponse`, `PublicAnnouncementResponse`) with `Cache-Control: no-store`.

## 10. Frontend Token Handling, CORS & Revocation
- **Frontend:** PKCE in-memory / session-scoped token handling; no client secret in Vite env vars.
- **CORS:** Explicit allowed origins (`http://localhost:5173` for local dev, HTTPS origin for prod); `Authorization` and `Idempotency-Key` headers allowed.
- **Revocation:** Cognito token revocation handles refresh tokens; immediate business revocation is enforced by `OperatorMembershipItem.status != ACTIVE` in DynamoDB (checked before idempotent replay).

## 11. Environment Configuration Plan
- `local`: `jansignal.openapi.public-docs-enabled=true`, DynamoDB Local endpoint, optional Cognito `issuer-uri`.
- `prod`: `jansignal.openapi.public-docs-enabled=false`, externalized `COGNITO_ISSUER_URI` and `COGNITO_CLIENT_ID`, fail-closed if missing.

## 12. AWS Provisioning & Cost Plan (Step 8.2)
- **Resources:** Cognito User Pool ( Essentials/Lite tier, free up to 50,000 MAUs), Public App Client (PKCE, no secret), Managed Login domain, callback/logout URLs.
- **Onboarding:** Admin-created operator accounts (self-registration disabled); least-privilege IAM for provisioning.

## 13. Threat Model & Testing Strategy
- Threats covered: forged JWT, wrong `iss`/`client_id`/`token_use=id`, expired token, cross-tenant/venue IDOR, role escalation, membership revocation bypass, idempotent replay after revocation, CORS misconfiguration.
- Tests: Mocked `Jwt` MVC tests + cryptographic signed-JWT `JwtDecoder` unit tests + real Cognito token integration in Step 8.9.

## 14. Outstanding Tracked Security & Reconciliation Safeguards
- Direct `SUBJLOCK` discovery independent of `GSI2`, post-commit reconciliation failure recovery, guarded conflict creation against stale authority, concurrent conflict generation, six-domain end-to-end reconciliation, and exact candidate fingerprint approval binding remain tracked for Milestone 9 hardening.

## 15. Official References
- AWS Cognito User Pools & Access Token Claims (`token_use`, `client_id`, JWKS)
- Spring Security OAuth2 Resource Server (`JwtDecoder`, `JwtValidators`, `SecurityFilterChain`)
