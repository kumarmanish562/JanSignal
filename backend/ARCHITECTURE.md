# Backend foundation

The backend is a feature based modular monolith under `com.nobitech.jansignal`. Shared infrastructure belongs in `common.exception`, `common.response`, and `common.validation`; application configuration belongs in `config`. Add feature packages only when implementing their first meaningful behavior: `auth`, `venue`, `announcement`, `reconciliation`, `publication`, `audit`, `transcription`, `extraction`, and `translation`. Features should own their models and services and communicate through narrow Java interfaces/events where needed. Do not create empty marker types.

Spring Security permits only GET health checks without authentication. Other routes require authentication. When `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` is configured, requests must carry a valid JWT from that issuer (planned: AWS Cognito). Without an issuer, the application fails closed: protected routes return 401 and no operator authentication is available. Configure a trusted Cognito issuer before enabling operator access. No credentials belong in source control. Local, development, and production profiles hold non-secret operational settings only.

The global REST advice returns Spring `ProblemDetail` responses with generic unexpected-error details. Full exceptions are logged server-side; never place secrets, tokens, personal data, or stack traces in an API response. Add safe, field-level validation details only for client input errors.

Future persistence and AI integrations are intentionally out of scope for this foundation. See [01-database-requirements.md](file:///m:/SpringBoot/Project/JanSignal/docs/database/01-database-requirements.md) for the Step 4.1 universal database requirements analysis.
