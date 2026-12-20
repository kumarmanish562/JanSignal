# JanSignal — Universal Authorization, Multi-Tenant Data Isolation & Security Architecture (Step 4.6)

**Document Status:** Draft for Milestone 4, Step 4.6  
**Project:** JanSignal (Team NobiTech — AWS Winter Hacks 2026)  
**Target Table:** `jansignal-{env}-core`  
**Guiding Principle:** *AI understands. Java validates. Humans verify. JanSignal delivers correct information to everyone.*

---

## 1. Executive Summary

This document defines the **security, authorization, and multi-tenant data isolation architecture** for JanSignal, building on Steps 4.1–4.5 (`01-database-requirements.md` through `05-index-design.md`).

Key security decisions:
- **Fail-Closed Authentication:** Spring Security rejects all non-health/non-public requests when Cognito JWT issuer is unconfigured (`401`).
- **Java-Layer Authorization:** DynamoDB keys alone do not enforce security. Every protected operation resolves Cognito `issuer` + `sub` against `OperatorMembership` via strongly consistent base-table `GetItem`.
- **Transactional Authorization:** Critical writes (`AP-014`, `AP-017`, `AP-025`, `AP-031`) include `ConditionCheck` on `OperatorMembership` (`status = ACTIVE`) inside `TransactWriteItems` to prevent TOCTOU (time-of-check/time-of-use) revocation races.
- **Public Feed Consistency Correction:** `GSI1` candidate discovery for `AP-032` is revalidated against authoritative `CurrentPublication` (`SK = CURRENT`) or filtered strictly so stale GSI entries never serve superseded or withdrawn content.

---

## 2. Existing Repository Inspection

- **SecurityConfig.java:** Configures OAuth2 JWT Resource Server when `spring.security.oauth2.resourceserver.jwt.issuer-uri` is set; otherwise fails closed (`401`) on all routes except `GET /actuator/health` and `/actuator/health/**`.
- **application.properties:** Hides stack traces, exception messages, and binding errors (`ProblemDetail` via `GlobalExceptionHandler`).
- **FoundationIntegrationTests.java:** Verifies health endpoint is public, protected routes return `401`, and exceptions map to safe `ProblemDetail` responses.
- **Cognito Status:** Planned; not yet implemented.

---

## 3. Confirmed Architecture

- Single-table DynamoDB (`jansignal-{env}-core`), string `PK`/`SK`, 2 sparse `INCLUDE` GSIs (`GSI1`, `GSI2`), `PublicVenueLookup`, 38 access patterns (`AP-001`–`AP-038`), S3 for audio, Cognito for auth.

---

## 4. Trust Boundaries

```mermaid
flowchart LR
    Pub["Public User (Untrusted)"] -->|"Anonymous HTTPS"| API["Spring Boot Backend"]
    Op["Operator / React UI (Untrusted Input)"] -->|"Cognito JWT"| API
    AI["AI / Extraction (Untrusted Output)"] -->|"Drafts Only"| API
    API -->|"Verified JWT (iss, sub, client_id)"| Cog["Amazon Cognito"]
    API -->|"IAM Role + App Auth"| DDB["DynamoDB: jansignal-{env}-core"]
    API -->|"IAM Role (Private Bucket)"| S3["Amazon S3 (Audio)"]
```

- **Untrusted:** All client inputs, query parameters, pagination cursors, QR slugs, and AI-extracted drafts.
- **Trusted:** Verified Cognito JWT claims (`iss`, `sub`, `token_use`), server-side `OperatorMembership`, and `CurrentPublication`.

---

## 5. Authentication Architecture (Amazon Cognito)

- **JWT Validation:** Verify signature via Cognito JWKS, `iss` matches configured User Pool URI, `exp` not expired, `token_use == "access"` (do not interchange access tokens and ID tokens), and `client_id` matches allowed app client.
- **Identity Extraction:** Extract `(iss, sub)` from the validated JWT—never from request bodies or query parameters.
- **Revocation:** Cognito JWTs remain valid until `exp`; therefore, `OperatorMembership.status` in DynamoDB is the authoritative revocation check.

---

## 6. Tenant Ownership & 7. Venue Ownership

- **Tenant:** Root organization boundary (`TENANT#<tenantId>`). Disabled tenants (`status != ACTIVE`) block all operator writes and public feeds.
- **Venue:** Physical/logical site (`VENUE#<venueId>`) owned by one `Tenant`. Disabled venues (`status != ACTIVE`) return `404` on `AP-007` and `AP-032`.
- **Domain vs. Tenant:** `domainType` (Railway, Airport, Hospital, University, Wedding, Festival) is a venue configuration, never a security boundary.

---

## 8. Role and Permission Model & 9. Permission Matrix

MVP Roles: `TENANT_ADMIN`, `OPERATOR`, `VERIFIER`, `PUBLIC` (anonymous). *(One user may hold multiple roles; `TENANT_ADMIN` does not automatically grant `VERIFIER` unless assigned.)*

| Action | `PUBLIC` | `OPERATOR` | `VERIFIER` | `TENANT_ADMIN` |
| :--- | :---: | :---: | :---: | :---: |
| Public Feed / QR / Published Details (`AP-007`, `AP-032`, `AP-033`, `AP-035`) | Yes | Yes | Yes | Yes |
| Create / Edit Draft (`AP-010`, `AP-012`) | No | Yes | Yes | No (unless `OPERATOR`) |
| Verify / Reject / Publish / Supersede (`AP-014`, `AP-015`, `AP-017`, `AP-025`) | No | No | Yes | No (unless `VERIFIER`) |
| Withdraw (`AP-031`) | No | Yes | Yes | No |
| Manage Tenant / Venue / Memberships / Audit (`AP-001`–`AP-006`, `AP-034`) | No | No | No | Yes |

*(Self-verification: For 4-day hackathon MVP, an operator with both `OPERATOR` and `VERIFIER` roles may verify; strict separation of duties can be toggled per tenant later.)*

---

## 10. OperatorMembership Security

- **Base-Table Key:** `PK = TENANT#<tenantId>`, `SK = OP#<issuer>#<sub>`.
- **Attributes:** `roles` (Set), `venueIds` (empty = all venues in tenant; non-empty = restricted list), `status` (`ACTIVE`, `SUSPENDED`, `REVOKED`), `revision` (optimistic lock).
- **GSI2 Reverse Lookup:** `GSI2PK = USER#<issuer>#<sub>`, `GSI2SK = TENANT#<tenantId>` (amended to include `venueIds` summary; critical auth still reads base table).

---

## 11. Authorization Service Design

A straightforward Spring `@Service` (`AuthorizationService`) using constructor injection:
1. Extract `(iss, sub)` from `SecurityContextHolder`.
2. Strongly consistent `GetItem` on `OperatorMembership` (`AP-008`).
3. Verify `status == ACTIVE`, `venueId` in `venueIds` (if non-empty), and required role.
4. Verify `Tenant.status == ACTIVE` and `Venue.status == ACTIVE`.

---

## 12. Repository Isolation

- Every repository method for operational data requires `(tenantId, venueId)` from the validated `AuthorizedContext`—never raw unvalidated controller parameters.
- Pagination cursors (`LastEvaluatedKey`) are wrapped in opaque tokens bound to `(tenantId, venueId, queryType)` and rejected (`403`/`400`) if replayed across tenants.

---

## 13. GSI Security Review

- **Amendment:** `GSI2` `USER#<issuer>#<sub>` stores internal Cognito `sub` for authenticated reverse lookup—this is **internal** and must never be exposed on public endpoints.
- **Sparse Rules:** `AuditEvent` (`GSI1PK = AUDIT#...`) and `OperatorMembership` (`GSI2PK = USER#...`) have their own prefixes and never mix with `VERIFYQ#`.

---

## 14. Public Feed Consistency Correction (Amendment)

- **Issue:** `GSI1` is eventually consistent; after `AP-025` (Supersession) or `AP-031` (Withdrawal), `GSI1` could briefly return a stale item.
- **MVP Strategy:** `GSI1` discovers candidate `announcementId`s for `AP-032`, and for high-safety feeds (or `AP-033` detail), the backend revalidates `CurrentPublication` (`SK = CURRENT`) with `GetItem` (or `BatchGetItem`) and filters `expiresAt > now`. Raw DynamoDB items are never returned; DTOs strip all internal fields.

---

## 15. Subject Uniqueness Safeguards (Amendment)

- For categories requiring single active publication per `(subjectType, subjectIdentifier, occurrenceKey, category)`, `SUBJLOCK` (`PK = TENANT#<tenantId>#VENUE#<venueId>#SUBJLOCK#<subjectHash>`, `SK = <category>`) is **mandatory** in `TransactWriteItems` (`attribute_not_exists(PK)`).
- `GENERAL` announcements do not use `SUBJLOCK`.

---

## 16. Transactional Authorization

To prevent TOCTOU races where an operator's membership is revoked mid-request:
- `AP-014` (Verify), `AP-017` (Publish), `AP-025` (Supersede), and `AP-031` (Withdraw) include a `ConditionCheck` on `OperatorMembership` (`status = :active`) inside `TransactWriteItems`.

---

## 17. Announcement Lifecycle Authorization

- `DRAFT` → `PENDING_VERIFICATION` (`OPERATOR+`).
- `PENDING_VERIFICATION` → `VERIFIED` / `REJECTED` (`VERIFIER+`).
- `VERIFIED` → `PUBLISHED` / `SUPERSEDED` (`VERIFIER+`).
- Verification and publication remain separate logical operations (even if a UI button triggers both sequentially).

---

## 18. Public QR Access

- `PublicVenueLookup` (`PK = PUBVENUE#<qrOrSlug>`, `SK = META`) resolves `tenantId` + `venueId` anonymously.
- A QR code is **not** an authentication credential and never grants operator permissions.

---

## 19. API Security Conventions

- `401 Unauthorized`: Missing/invalid/expired JWT.
- `403 Forbidden`: Valid JWT, but missing `OperatorMembership`, wrong role, or wrong tenant/venue.
- `404 Not Found`: Missing resource or disabled venue/tenant (avoids leaking cross-tenant existence).
- `409 Conflict`: Optimistic lock (`expectedRevision`) or idempotency hash mismatch.
- All errors return Spring `ProblemDetail` without stack traces or DB keys.

---

## 20. Data Classification

- **Public:** `CurrentPublication` DTOs, `Translation` (for published versions), public `Venue` metadata.
- **Internal:** `Tenant`, `Venue`, `DomainConfiguration`, `DRAFT`s, `ReconciliationRecord`, `ProcessingJob`, `IdempotencyRecord`.
- **Restricted:** `OperatorMembership`, `AuditEvent`.
- **Security-Sensitive:** Cognito credentials/tokens (never in DynamoDB).
- **Hospital Privacy:** Zero patient PII in any record.

---

## 21. AWS Infrastructure Security

- **Local:** Dummy local credentials + explicit local endpoint; never personal AWS root credentials.
- **Cloud:** EC2/ECS IAM role scoped strictly to `jansignal-{env}-core` and its GSIs + private S3 audio bucket.
- **Note:** A shared application IAM role does **not** enforce per-operator tenant isolation—Java `AuthorizationService` does.

---

## 22. Threat Model (Design Estimates)

| ID | Threat | Severity | Control |
| :--- | :--- | :--- | :--- |
| **T-01** | Cross-tenant IDOR | Critical | Derive `tenantId` from `OperatorMembership`, never trust raw client IDs |
| **T-02** | Forged / wrong-issuer JWT | Critical | Spring Security Cognito JWKS + `iss` + `token_use=access` validation |
| **T-03** | Revoked membership race (TOCTOU) | High | `ConditionCheck` on `OperatorMembership.status = ACTIVE` in `TransactWriteItems` |
| **T-04** | Stale GSI serving superseded/withdrawn feed | High | Base-table `CurrentPublication` revalidation + `expiresAt > now` filter |
| **T-05** | Hospital patient PII in announcement | High | Domain validation rules + human verification before publish |
| **T-06** | AI-generated malicious/incorrect content | High | AI outputs `DRAFT` only; human `VERIFIER` required before publish |

---

## 23. Complete 38-Pattern Security Matrix

- **Anonymous Public (`AP-007`, `AP-032`, `AP-033`, `AP-035`):** No JWT; `CurrentPublication` / `PublicVenueLookup` only; `expiresAt > now`.
- **Authenticated Operator (`AP-010`, `AP-012`, `AP-031`):** JWT + `ACTIVE` `OPERATOR+` membership for `(tenantId, venueId)`.
- **Authenticated Verifier (`AP-013`–`AP-015`, `AP-017`, `AP-023`–`AP-025`):** JWT + `ACTIVE` `VERIFIER+` membership + transactional `ConditionCheck`.
- **Tenant Admin (`AP-001`–`AP-006`, `AP-034`):** JWT + `ACTIVE` `TENANT_ADMIN` membership.
- **Internal Services (`AP-008`, `AP-009`, `AP-016`, `AP-020`–`AP-022`, `AP-026`–`AP-030`, `AP-036`–`AP-038`):** Scoped to validated `tenantId`/`venueId`.

---

## 24. Security Test Strategy

Planned tests (to be implemented in later milestones):
- Missing/invalid/expired/wrong-issuer JWT → `401`.
- Valid JWT without `OperatorMembership` or wrong venue/role → `403`.
- Revoked membership mid-publish → `403`/`409`.
- Cross-tenant cursor replay → `403`/`400`.
- Expired/withdrawn/superseded content excluded from `AP-032`/`AP-033`.

---

## 25. Architecture Amendments

1. **Public Feed Revalidation:** `AP-032` revalidates `GSI1` candidates against `CurrentPublication` (`SK = CURRENT`) to prevent stale GSI leakage.
2. **Mandatory `SUBJLOCK`:** Required for categories with strict `(subject, occurrence, category)` uniqueness.
3. **Transactional `ConditionCheck`:** `OperatorMembership.status = ACTIVE` checked inside `TransactWriteItems` for `AP-014`, `AP-017`, `AP-025`, `AP-031`.

---

## 26. MVP Scope & 27. Deferred Enhancements

- **MVP (Day 1):** Cognito JWT validation, `OperatorMembership` base-table check, transactional `ConditionCheck`, public QR/feed data minimization.
- **Deferred:** Strict creator-vs-verifier separation of duties, fine-grained custom RBAC policies.

---

## 28. Risks and Unresolved Decisions

- Cognito `token_use` and `client_id` exact claim names to be verified when Cognito User Pool is provisioned in Day 3.

---

## 29. Acceptance Criteria for Step 4.6

- [x] Trust boundaries, Cognito JWT validation, RBAC matrix, and `OperatorMembership` security defined.
- [x] TOCTOU transactional authorization, public feed revalidation, and `SUBJLOCK` amendments documented.
- [x] All 38 access patterns mapped to security controls.
- [x] No Java files, `pom.xml`, or AWS resources created or modified.

---

## 30. Inputs for Step 4.7 (Entity & Repository Design / Implementation Planning)

Step 4.7 will use this security architecture to design the Java domain models, `AuthorizedContext`, repository interfaces, and exception mappings.

---

## References
- AWS Cognito Developer Guide: Verifying a JSON Web Token (`iss`, `token_use`, `client_id`, `exp`)
- Spring Security Reference: OAuth 2.0 Resource Server JWT
- OWASP Top 10 (A01:2021 Broken Access Control / IDOR)
