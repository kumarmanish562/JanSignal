# Milestone 12.1 — AWS SDK Dependency and Compatibility Assessment

**Status:** PASS  
**Date:** 2026-12-18  
**Java:** Amazon Corretto `21.0.13.1` (`<java.version>21</java.version>`)  
**Spring Boot:** `4.2.0` (`spring-boot-starter-parent`)  
**AWS SDK for Java v2 BOM:** `2.30.38` (`software.amazon.awssdk:bom`)  

---

## 1. Existing AWS SDK Dependency Inventory

Verified via `.\mvnw.cmd -o dependency:tree "-Dincludes=software.amazon.awssdk:*"`:

- **Direct dependencies:**
  - `software.amazon.awssdk:dynamodb:2.30.38` (`compile`)
  - `software.amazon.awssdk:dynamodb-enhanced:2.30.38` (`compile`)
- **Transitive AWS SDK modules (all aligned at `2.30.38`):**
  - `auth`, `regions`, `profiles`, `sdk-core`, `aws-core`, `aws-json-protocol`, `protocol-core`, `http-auth`, `http-auth-aws`, `http-auth-aws-eventstream`, `http-auth-spi`, `identity-spi`, `http-client-spi`, `retries`, `retries-spi`, `checksums`, `checksums-spi`, `metrics-spi`, `json-utils`, `endpoints-spi`, `annotations`, `utils`, `third-party-jackson-core`
  - `apache-client:2.30.38` (`runtime`)
  - `netty-nio-client:2.30.38` (`runtime`)

No mixed AWS SDK versions or Jackson conflicts were observed.

---

## 2. Module-by-Module Assessment

| Module | Need | Status | Notes |
| :--- | :--- | :--- | :--- |
| `bom` | Retain | Present (`2.30.38`) | Compatible with Java 21 and Spring Boot 4.2.0; no blind upgrade needed |
| `dynamodb` | Retain | Present (`2.30.38`) | Core DynamoDB client |
| `dynamodb-enhanced` | Retain | Present (`2.30.38`) | Enhanced Client mapping |
| `auth`, `regions` | Transitive | Present (`2.30.38`) | Supplied by `dynamodb`; no direct declaration required |
| `sso`, `ssooidc` | **Add** | **Missing** | Required at runtime by `DefaultCredentialsProvider` for IAM Identity Center (`jansignal-dev` SSO profile) and token refresh |
| `sts` | Optional | Missing | Only needed if explicitly calling STS `GetCallerIdentity` or `AssumeRole` from Java; not required for `DefaultCredentialsProvider` SSO |
| `s3` | **Add** | **Missing** | Required for `jansignal-dev-audio-714652266520` audio storage |
| `transcribe` | **Add** | **Missing** | Required for batch transcription (`StartTranscriptionJob`, `GetTranscriptionJob`) |
| `transcribestreaming` | **Add** | **Missing** | Required for HTTP/2 bidirectional streaming (`StartStreamTranscription`) |
| `bedrockruntime` | **Add** | **Missing** | Required for Amazon Nova Lite (`apac.amazon.nova-lite-v1:0`) `Converse` / `InvokeModel` |
| `translate` | **Add** | **Missing** | Required for `TranslateText` |
| `netty-nio-client` | Transitive | Present (`runtime`) | Supplied transitively; declare explicitly only if `NettyNioAsyncHttpClient` builder is referenced in Java code |
| `polly`, `cloudwatchlogs` | Defer | Missing | Deferred per Milestone 11.2 scope |

---

## 3. IAM Identity Center (SSO) & Credential-Provider Compatibility

- `DynamoDbConfig` uses `StaticCredentialsProvider` for `LOCAL` mode (preserving DynamoDB Local isolation) and `DefaultCredentialsProvider.create()` for `CLOUD` mode.
- `DefaultCredentialsProvider` supports `AWS_PROFILE=jansignal-dev`, `AWS_REGION=ap-south-1`, and future EC2 instance-profile credentials.
- **Gap identified:** `sso` and `ssooidc` are not currently on the classpath. Adding both modules enables `DefaultCredentialsProvider` to resolve and refresh temporary IAM Identity Center SSO credentials without reading raw SSO cache tokens.

---

## 4. HTTP Client & Streaming Assessment

- **Synchronous clients** (`DynamoDbClient`, `S3Client`, `TranscribeClient`, `BedrockRuntimeClient`, `TranslateClient`): Use `apache-client` (`2.30.38`, already on `runtime` classpath) with connection pooling and explicit `apiCallTimeout` / `apiCallAttemptTimeout`.
- **Asynchronous / Streaming client** (`TranscribeStreamingAsyncClient`): Requires HTTP/2 via `netty-nio-client` (`2.30.38`, already on `runtime` classpath).
- **Lifecycle:** Register each client as a Spring `@Bean(destroyMethod = "close")` so connection pools are cleanly released on shutdown.

---

## 5. Proposed Minimal Maven Dependency Additions (`pom.xml`)

Retain `<aws.sdk.version>2.30.38</aws.sdk.version>` and `software.amazon.awssdk:bom`. Add under `<dependencies>`:

```xml
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>sso</artifactId>
		</dependency>
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>ssooidc</artifactId>
		</dependency>
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>s3</artifactId>
		</dependency>
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>transcribe</artifactId>
		</dependency>
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>transcribestreaming</artifactId>
		</dependency>
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>bedrockruntime</artifactId>
		</dependency>
		<dependency>
			<groupId>software.amazon.awssdk</groupId>
			<artifactId>translate</artifactId>
		</dependency>
```

*(No `pom.xml` modifications were made in Milestone 12.1.)*
