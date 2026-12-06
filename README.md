# usermanagement

Customer profile service for the ecommerce platform. A signed-in user creates and edits their own
profile; admins can list and manage all profiles. Every change is published to Kafka on
`users.v1` so other services (cart) know which users exist without calling this one.

| | |
| --- | --- |
| Language / framework | Java 21, Spring Boot 4.2 (virtual threads) |
| Storage | PostgreSQL 17, schema managed by Flyway |
| Messaging | Kafka, transactional outbox |
| Security | OAuth2 resource server, JWT bearer tokens |
| Ports | 9001 API, 9101 management locally; 8080 and 8081 in containers |

## Design

```
            HTTPS + JWT                                      users.v1
 client ───────────────▶ api ──▶ domain ──▶ persistence ──▶ Postgres ──▶ outbox relay ──▶ Kafka
                          │        │                          ▲
                          │        └── OutboxWriter ──────────┘  (same transaction)
                          └── error (problem+json), security (JWT, roles)
```

| Package | Responsibility |
| --- | --- |
| `api` | REST controllers, request and response records, paging, OpenAPI annotations |
| `domain` | `UserEntity`, `UserService` business rules, sealed `DomainException` hierarchy |
| `persistence` | Spring Data repositories |
| `events` | Event payloads, CloudEvents-style envelope, outbox writer and relay |
| `security` | Filter chain, Keycloak role mapping, problem JSON for 401 and 403 |
| `error` | Global exception handler: every error is `application/problem+json` |
| `config` | Validated `@ConfigurationProperties`, Kafka topic creation, OpenAPI, clock |

ArchUnit tests (`ArchitectureTest`) enforce these boundaries: controllers never touch repositories
or the outbox, and the domain never imports web types.

**Identity.** A profile's ID is the token's `sub` claim, so each login has exactly one profile and
no separate user ID mapping is needed.

**Transactional outbox.** `UserService` saves the profile and an `outbox_messages` row in the same
transaction. `OutboxRelay` polls every 500 ms, locks pending rows with `FOR UPDATE SKIP LOCKED`
(safe with several pods), publishes them in order and marks them sent. A failed send stops the
batch so later events for the same user never overtake earlier ones. Delivery is at least once;
consumers drop duplicates by event ID. Published rows are deleted after 7 days.

**Data minimization.** Events carry the user ID and display name only. Email addresses stay in
this service.

## API

All routes need `Authorization: Bearer <JWT>` from the configured issuer with audience
`ecommerce-api`. Swagger UI: `http://localhost:9001/swagger-ui.html` (disabled in prod).

| Method and path | Who | Result |
| --- | --- | --- |
| `POST /api/v1/users` | any signed-in user | 201, creates the caller's profile; 409 `USER_ALREADY_REGISTERED` or `USER_EMAIL_TAKEN` |
| `GET /api/v1/users/me` | any signed-in user | 200, the caller's profile |
| `GET /api/v1/users/{id}` | that user or `admin` | 200; 404 `USER_NOT_FOUND` |
| `PUT /api/v1/users/{id}` | that user or `admin` | 200; 409 `USER_EMAIL_TAKEN` or `CONCURRENT_UPDATE` |
| `GET /api/v1/users?page=0&size=20` | `admin` | 200, paged list, oldest first |

Request body for `POST` and `PUT`:

```json
{ "name": "Ada Lovelace", "email": "ada@example.test" }
```

Errors follow RFC 9457 and always include a stable `code`:

```json
{
  "type": "about:blank",
  "title": "Bad Request",
  "status": 400,
  "detail": "Request validation failed",
  "instance": "/api/v1/users",
  "code": "VALIDATION_FAILED",
  "traceId": "4bf92f3577b34da6a3ce929d0e0e4736",
  "violations": [{ "field": "email", "message": "must be a well-formed email address" }]
}
```

| Code | Status | Meaning |
| --- | --- | --- |
| `VALIDATION_FAILED` | 400 | One or more fields or parameters are invalid; see `violations` |
| `MALFORMED_BODY` | 400 | Body missing, not JSON, wrong types, or unknown fields |
| `INVALID_PARAMETER` | 400 | A path or query value has the wrong type, such as a bad UUID |
| `UNAUTHENTICATED` | 401 | No token, or the token is invalid or expired |
| `ACCESS_DENIED` | 403 | The token's user or roles do not allow this operation |
| `USER_NOT_FOUND` | 404 | No such profile |
| `USER_ALREADY_REGISTERED`, `USER_EMAIL_TAKEN`, `CONCURRENT_UPDATE` | 409 | Conflicts with current state |
| `RESOURCE_BUSY` | 503 | Database lock timeout; retry after `Retry-After` |
| `INTERNAL_ERROR` | 500 | Unexpected; quote `errorId` and `traceId` |

## Events published

Topic `users.v1`, key = user ID. Envelope:

```json
{
  "id": "0d5c...",
  "type": "com.ecommerce.users.UserRegistered",
  "source": "/ecommerce/usermanagement",
  "subject": "2f1c3e5a-...",
  "time": "2026-12-05T12:00:00Z",
  "dataVersion": 1,
  "data": { "userId": "2f1c3e5a-...", "name": "Ada Lovelace" }
}
```

| Type | When |
| --- | --- |
| `com.ecommerce.users.UserRegistered` | A profile was created |
| `com.ecommerce.users.UserUpdated` | A profile's name or email changed |

This service consumes no topics.

## Configuration

| Variable | Default | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | none | `local`, `dev`, `staging` or `prod` |
| `PORT` / `MANAGEMENT_PORT` | 9001 / 9101 | API and actuator ports |
| `DATABASE_URL` | `jdbc:postgresql://localhost:5432/users` | JDBC URL |
| `DATABASE_USERNAME` / `DATABASE_PASSWORD` | `users` / empty | Database credentials (from Secrets Manager in AWS) |
| `DATABASE_POOL_SIZE` | 10 | Hikari pool size |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:9092` | Kafka brokers |
| `OAUTH2_ISSUER_URI` | `http://localhost:8180/realms/ecommerce` | Token issuer |
| `OAUTH2_AUDIENCE` | `ecommerce-api` | Required `aud` claim |
| `TRACING_SAMPLING_PROBABILITY` | 0.1 (1.0 local and dev) | Share of requests traced |
| `MANAGEMENT_OPENTELEMETRY_TRACING_EXPORT_OTLP_ENDPOINT` | unset | OTLP traces endpoint |

`app.*` settings (outbox interval, batch size, topic creation) are bound to the validated
`AppProperties` record, so a bad value stops startup. Profiles:

| Profile | Used by | Differences |
| --- | --- | --- |
| `local` | developers, Docker Compose | Creates topics, plain logs, full tracing |
| `test` | integration tests | Testcontainers Postgres and Kafka |
| `dev`, `staging`, `prod` | EKS | MSK over IAM, JSON (ECS) logs, Swagger off in prod |

## How to run

### Tests

```bash
mvn verify
```

Runs unit tests, MVC slice tests, ArchUnit rules and integration tests against real Postgres and
Kafka in Docker (Testcontainers). Without Docker the integration tests are skipped. CI enforces
80% line coverage; the JaCoCo report is in `target/site/jacoco/index.html`.

### Locally with the platform stack

The [ecommerce-platform](../ecommerce-platform) repo starts Postgres, Kafka, Keycloak and all
services with Docker Compose:

```bash
cd ../ecommerce-platform
docker compose up -d
```

To run only this service from your IDE against that stack:

```bash
docker compose -f ../ecommerce-platform/compose.yaml up -d postgres kafka keycloak
SPRING_PROFILES_ACTIVE=local mvn spring-boot:run
```

Get a token for the test user `alice` (password `alice`) and call the API:

```bash
TOKEN=$(curl -s -d grant_type=password -d client_id=ecommerce-cli -d username=alice -d password=alice \
  http://localhost:8180/realms/ecommerce/protocol/openid-connect/token | jq -r .access_token)
curl -s -X POST localhost:9001/api/v1/users -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' -d '{"name":"Alice","email":"alice@example.test"}'
```

### Docker image

```bash
docker build -t ecommerce/usermanagement:dev .
```

Multi-stage build on Eclipse Temurin 21; runs as a non-root user with Spring Boot's layered jar.

### Kubernetes

The Helm chart is in `deploy/helm/usermanagement` with values per environment:

```bash
helm upgrade --install usermanagement deploy/helm/usermanagement -n ecommerce \
  -f deploy/helm/usermanagement/values-dev.yaml \
  --set image.tag=<git-sha> \
  --set config.DATABASE_URL=<terraform output database_jdbc_url> \
  --set externalSecret.remoteKey=<terraform output database_secret_arn> \
  --set config.KAFKA_BOOTSTRAP_SERVERS=<platform output msk_bootstrap_brokers_iam> \
  --set config.OAUTH2_ISSUER_URI=<issuer>
```

It deploys the service with probes, resource limits, a read-only root file system, an HPA, a
PodDisruptionBudget, a NetworkPolicy, a ServiceMonitor for Prometheus, an ALB Ingress for
`/api/v1/users`, and an ExternalSecret that copies the database credentials from Secrets Manager.
CI normally does this; see below.

### AWS infrastructure (Terraform)

`infra/terraform` creates what this service owns. Shared infrastructure (VPC, EKS, MSK, ingress
controller, External Secrets) comes from `ecommerce-platform`.

| Stack | Creates |
| --- | --- |
| `envs/shared` | ECR repository (immutable tags, scan on push) |
| `envs/dev`, `staging`, `prod` | RDS Postgres 17 (encrypted, SSL only, managed password, Multi-AZ in prod), `users.v1` topic, IAM role for the pods bound with EKS Pod Identity |

```bash
cp infra/terraform/envs/backend.hcl.example infra/terraform/envs/backend.hcl   # fill in the bucket
cd infra/terraform/envs/dev
terraform init -backend-config=../backend.hcl
terraform plan -var state_bucket=<bucket>
```

## CI/CD

`.github/workflows/ci.yml` calls the shared pipeline in `ecommerce-platform`: build and test,
CodeQL, dependency and image scans, Helm lint, Terraform checks and plan on pull requests; on
`main` it pushes the image to ECR and deploys to dev, then to staging and prod after approval in
GitHub environments.
