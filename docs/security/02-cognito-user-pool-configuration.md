# JanSignal — Amazon Cognito User Pool Configuration (Milestone 8, Step 8.2)

> **Status:** Provisioned via AWS Console — **OIDC Discovery & JWKS Independently Verified**; **App Client ID** pending from AWS Console for Step 8.3.

## 1. Independently Verified Endpoints (HTTPS)
- **Issuer:** `https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu`
- **OIDC Discovery:** `https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu/.well-known/openid-configuration` (HTTP 200)
- **JWKS URI:** `https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu/.well-known/jwks.json` (HTTP 200, `2` RSA signing keys)
- **Authorization Endpoint:** `https://ap-south-1sj8fydugu.auth.ap-south-1.amazoncognito.com/oauth2/authorize`
- **Token Endpoint:** `https://ap-south-1sj8fydugu.auth.ap-south-1.amazoncognito.com/oauth2/token`

## 2. Console-Confirmed Configuration
| Setting | Value |
| :--- | :--- |
| AWS Region | `ap-south-1` |
| User Pool Name / ID | `jansignal-dev-users` / `ap-south-1_SJ8FYdUgu` |
| Feature Plan | Essentials |
| App Client Name | `jansignal-dev-web` (Public SPA, **no client secret**) |
| App Client ID | `<APP_CLIENT_ID_FROM_CONSOLE>` |
| Managed Login Domain | `https://ap-south-1sj8fydugu.auth.ap-south-1.amazoncognito.com` |
| OAuth Grant / Scopes | Authorization Code / `openid`, `email`, `profile` |
| Callback / Logout URL | `http://localhost:5173/auth/callback` / `http://localhost:5173/` |
| Token Validity | Access: 30m, ID: 30m, Refresh: 7d |
| Self-Registration / Sign-In | Disabled / Email |
| Password Policy | Min length 12 |
| Token Revocation | Enabled |
| MFA | Disabled by user decision (dev trade-off; enable TOTP for prod) |

## 3. Environment Configuration Template (`backend`)
```properties
spring.security.oauth2.resourceserver.jwt.issuer-uri=https://cognito-idp.ap-south-1.amazonaws.com/ap-south-1_SJ8FYdUgu
jansignal.security.cognito.client-id=<APP_CLIENT_ID_FROM_CONSOLE>
```

## 4. Tracked Notes & Deferred Items
- **IAM Troubleshooting:** Local `personal` profile used root credentials and was blocked; non-root IAM CLI setup deferred.
- **Remaining:** Copy `jansignal-dev-web` **App Client ID** from AWS Console, verify deletion protection & operator onboarding, and proceed to Step 8.3 (Spring Security OAuth2 Resource Server integration).
