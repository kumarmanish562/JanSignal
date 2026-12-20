# JanSignal 2.0 — Milestone 27: Monitoring, Analytics & CloudWatch Preparation

## 1. Overview

Milestone 27 adds venue-scoped operational analytics, an immutable audit center, low-cardinality Micrometer metrics, and AWS CloudWatch deployment preparation without provisioning live AWS monitoring resources or incurring billable AI calls.

## 2. Backend Observability & Low-Cardinality Metrics

- **Actuator Endpoints**: `/actuator/health`, `/actuator/info`, and `/actuator/metrics` are exposed via Spring Boot Actuator.
- **Low-Cardinality Micrometer Metrics** (`OperationalMetricsService`):
  - `jansignal.sse.connections.active` (Gauge) — current active SSE subscriber count.
  - `jansignal.publication.events` (Counter, tag: `outcome`) — publication/supersession outcome counts.
  - `jansignal.analytics.requests` (Counter, tag: `result`) — analytics API request counts (`success`, `unauthorized`, etc.).
- **Cardinality Guard**: High-cardinality identifiers (`tenantId`, `venueId`, `announcementId`, `actorId`) are **never** used as Micrometer metric tags.

## 3. CloudWatch Agent Configuration (Preparation Only)

The prepared configuration file is located at:
- `infrastructure/cloudwatch/amazon-cloudwatch-agent.json`

### Log Groups & Retention
- **Development Log Group**: `/jansignal/dev/backend` (from `/var/log/jansignal/backend-dev.log`, 14-day retention)
- **Production Log Group**: `/jansignal/prod/backend` (from `/var/log/jansignal/backend-prod.log`, 14-day retention)

### Structured Logging
Spring Boot writes structured log lines containing timestamp, level, thread, logger, and correlation fields without logging JWTs, passwords, authorization codes, or PII.

## 4. EC2 IAM Role Permissions (Least-Privilege Preparation)

When deploying to EC2, attach an instance profile with CloudWatch Agent permissions scoped to the JanSignal log groups:

- `logs:CreateLogGroup` (for `/jansignal/dev/backend` and `/jansignal/prod/backend`)
- `logs:CreateLogStream`
- `logs:PutLogEvents`
- `logs:DescribeLogStreams`
- `logs:PutRetentionPolicy`

## 5. Recommended CloudWatch Alarms & Cost Control

- **5xx Error Rate Alarm**: Trigger when HTTP 5xx responses exceed threshold over 2 consecutive 5-minute periods.
- **Memory / JVM Heap Alarm**: Alert when EC2/JVM memory utilization stays above 85%.
- **Log Retention**: 14-day retention prevents unbounded CloudWatch Logs storage costs.
- **Free Tier / Low Cost**: Keeping metrics low-cardinality avoids custom-metric dimension explosion charges.
