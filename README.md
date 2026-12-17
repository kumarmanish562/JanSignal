# JanSignal

### Every Voice. Every Language. Every Person.

JanSignal is an AI-powered public announcement and
accessibility platform that transforms public announcements
into verified, structured, multilingual and actionable
digital information.

## Team

- Team: NobiTech
- Hackathon: AWS Winter Hacks 2026
- Developer: Manish Kumar

## Technology Stack

- Java 21
- Spring Boot
- Maven
- React
- TypeScript
- Amazon Web Services
- Amazon DynamoDB

## Project Architecture

- Modular Monolith
- REST API
- Human-verified announcement reconciliation
- Multilingual public announcement feed

## Project Status

Phase 4 (DynamoDB persistence, key design, repositories, and atomic lifecycle transactions) is complete.

## Local DynamoDB & Testing

Start DynamoDB Local and create `jansignal-local-core`:

```powershell
.\scripts\start-dynamodb-local.ps1
.\scripts\create-dynamodb-table.ps1
```

Run unit/foundation tests and DynamoDB Local integration tests:

```powershell
cd backend
.\mvnw.cmd clean verify "-DexcludedGroups=dynamodb-local"
.\mvnw.cmd test "-Dtest=DynamoDbLocalConnectivityIT,DynamoDbLocalMappingIT,DynamoDbLocalRepositoriesIT,DynamoDbLocalTransactionsIT,ComprehensiveDynamoDbIT,SecurityAndRaceVerificationIT" "-Dgroups=dynamodb-local"
```

## Guiding Principle

AI understands. Java validates.
Humans verify. JanSignal delivers correct
information to everyone.
