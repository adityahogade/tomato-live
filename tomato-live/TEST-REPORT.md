# Automated Test Report

## Executions

| Command | Result | Tests | Passed | Failed | Errors | Skipped |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| `mvn clean test` | BUILD SUCCESS | 65 | 65 | 0 | 0 | 0 |
| `mvn clean verify` | BUILD SUCCESS | 65 | 65 | 0 | 0 | 0 |

Both commands ran with Java 21.0.12.1 and Docker Desktop. Testcontainers detected the
Windows named-pipe Docker endpoint, and all seven methods in
`TomatoLiveApplicationTests` executed.

## Coverage exercised

- Customer, restaurant, and rider registration; login response and invalid credentials.
- JWT claims, signature/expiry handling, authentication, and role authorization.
- Order creation, sequential idempotent replay/conflicts, and status transitions.
- Rider-location validation, ownership/role checks, Redis failure handling, heartbeat
  expiry, and nearby availability filtering.
- MockMvc API response/status assertions and the existing PostgreSQL schema mapping.

## Container test coverage executed

The Testcontainers integration class used isolated PostgreSQL and Redis containers;
it did not connect to Neon or Upstash. It covers:

- Application context startup and PostgreSQL UUID/JSONB persistence.
- Order creation, JSONB-backed idempotency replay and rollback.
- Concurrent duplicate order requests against PostgreSQL.
- Redis GEO location write/search and nearby-rider availability/capacity filtering.

## Not covered: behavior is not implemented

Dispatch offer creation/acceptance/expiry, rider offer-acceptance concurrency and
assignment capacity enforcement, payment webhook signature verification/idempotency,
SSE tracking, and support API grounding/tool calls have no corresponding production
workflow/API in this project. They were not represented by placeholder tests.

## Running tests and finding reports

Run from the project directory with Java 21 and Maven:

```powershell
mvn clean test
mvn clean verify
```

JUnit/Surefire text and XML reports are generated under `target/surefire-reports/`.
Java 21 and Docker are required for the full integration suite. Without Docker, the
Testcontainers class is skipped by its `disabledWithoutDocker` setting.
