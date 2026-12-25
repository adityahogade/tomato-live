# Tomato Live

Tomato Live is a Java 21 / Spring Boot 4.2.1 application using Maven and PostgreSQL.
Its JPA model validates the existing `public` schema; the application does not create
or migrate database tables.

## Database configuration

Set the following environment variables before starting the application:

| Variable | Description |
| --- | --- |
| `DB_URL` | PostgreSQL JDBC URL for `neondb`; use Neon SSL parameters, for example `jdbc:postgresql://<neon-host>/neondb?sslmode=require&channel_binding=require` |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `JWT_SECRET` | Random signing secret of at least 32 UTF-8 bytes |

Use `.env.example` as a placeholder reference. Do not commit `.env` or put credentials
in source control. The application uses HikariCP with a small development pool and
Hibernate `ddl-auto=validate`; it will fail at startup if the schema does not match.
Generate a signing secret locally (for example, `openssl rand -base64 48`) and keep it
outside source control.

## Authentication

`POST /api/auth/register` accepts an email, password (12–72 UTF-8 bytes), and role.
Public registration cannot create `ADMIN` users. `POST /api/auth/login` authenticates
an active user and returns a short-lived signed Bearer token. Other API requests require
that token; method-level role checks are enabled for role-protected endpoints.

## Order management

| Endpoint | Access |
| --- | --- |
| `POST /api/orders` | CUSTOMER; requires an `Idempotency-Key` header |
| `GET /api/orders/{id}` | Authenticated; limited to the customer's, restaurant's, or assigned rider's order, except ADMIN |
| `POST /api/orders/{id}/status` | Authenticated; status transitions are role- and state-checked |

Order totals are calculated from the submitted item quantities and prices. Repeating a
creation request with the same key and payload replays the original response; reusing a
key for a different request or user returns a conflict. The existing schema makes keys
globally unique. Customers may cancel their own orders while they are `PLACED`;
restaurants advance orders through `ACCEPTED` and `READY`, and assigned riders advance
them through `PICKED_UP` and `DELIVERED`. An `ORDER_READY` transition records a dispatch
event in the existing transactional outbox. A background worker processes outbox events
using `app.dispatch.outbox-poll-interval` (default `1s`) and
`app.dispatch.outbox-batch-size` (default `25`). It creates one pending offer for the
nearest eligible rider with `app.dispatch.offer-timeout` (default `30s`); it does not
create an assignment or change the order status. Each event is processed in its own
transaction, so one failure does not roll back other events in the same poll.

Orders still in `READY` with no active assignment or unexpired pending offer are checked
periodically using `app.dispatch.redispatch-interval` (default `30s`) and
`app.dispatch.redispatch-batch-size` (default `100`). This lets an order that had no
eligible riders be dispatched automatically after a rider becomes available.

Processing failures remain unpublished, increment `attempts`, and are retried by a later
poll. Unsupported event types are logged with their IDs and type details, retried up to
`app.dispatch.unsupported-event-max-attempts` (default `5`), then terminally parked by
setting `published_at`. The schema has no dead-letter state, so this timestamp is an
operational parking marker—not proof of successful processing. Operators must use the
error log to recover or replay parked events after their handler is available.

## Rider dispatch offers

| Endpoint | Access |
| --- | --- |
| `GET /api/riders/{id}/offers` | RIDER; returns only the authenticated rider's unexpired pending offers |
| `POST /api/riders/{id}/offers/{offerId}/accept` | RIDER; accepts only the authenticated rider's valid pending offer |

Retrieve an authenticated rider's pending offers:

```text
GET /api/riders/5be7f.../offers
Authorization: Bearer <jwt>
```

```json
{
  "offers": [
    {
      "offer_id": "9b21e...",
      "order_id": "cb4d2..."
    }
  ]
}
```

An empty array is returned when no pending, unexpired offers exist. Accepting an offer
uses a single database transaction and locks the order, rider, and offer rows in that
order. The transaction re-checks offer ownership and status, expiration, READY order state,
the active assignment, rider availability/activity, and active-assignment capacity before
creating exactly one assignment and recording `RIDER_ASSIGNED`. The order row lock and
existing `assignments.order_id` unique constraint prevent duplicate assignments; the
rider row lock and active-assignment count prevent a rider from exceeding capacity.
Competing pending offers for the accepted order are marked `EXPIRED`.

Example accept request:

```text
POST /api/riders/5be7f.../offers/9b21e.../accept
Authorization: Bearer <jwt>
```

```json
{
  "assignmentId": "2aa91...",
  "offerId": "9b21e...",
  "orderId": "cb4d2...",
  "riderId": "5be7f..."
}
```

Offers expire at `expiresAt`, using `app.dispatch.offer-timeout` (default `30s`) and UTC
timestamps. A bounded expiration worker runs every
`app.dispatch.offer-expiration-interval` (default `1s`) and processes at most
`app.dispatch.offer-expiration-batch-size` (default `100`) pending expired offers. A rider
cannot accept an offer after its timestamp even if the worker has not run.

Error responses use `{"error":"..."}`. Missing offers and riders return `404`, ownership
violations return `403`, and accepted, expired, unready, already assigned, unavailable,
capacity-full, or conflicting offers return `409`.

## Run the application

Requirements: Java 21 and Maven 3.9 or later. The included Maven Wrapper uses Maven
3.10.2, so a separate Maven installation is optional.

Set the environment variables in the shell, then run:

```powershell
.\mvnw.cmd spring-boot:run
```

In bash-compatible shells, use `./mvnw spring-boot:run`.

## Verify PostgreSQL connectivity

With valid database environment variables configured and the application running,
request the Actuator health endpoint:

```text
http://localhost:8080/actuator/health
```

The endpoint reports only overall health status; it does not expose database
credentials or connection details. A successful application startup also confirms
that Hibernate validated the existing schema.

## Tests

Run the complete test suite and Maven verification with:

```powershell
.\mvnw.cmd clean test
.\mvnw.cmd clean verify
```

JUnit 5, Mockito, and MockMvc are supplied by the Spring Boot test dependencies.
Unit tests use mocks and need no Neon or Upstash connection. Integration tests use
disposable PostgreSQL and Redis Testcontainers; they never use production credentials
or modify production data. Docker must be available for these tests. The
Testcontainers integration class is skipped when Docker is unavailable.

Surefire writes text and XML test reports to `target/surefire-reports/` during either
command. The existing API suite covers authentication and registration, role checks,
order creation/idempotency/status changes, rider location/search, dispatch offer
retrieval/acceptance/expiry, and concurrency guard behavior. Payment webhook signature
handling, SSE tracking, and support/tool calls are not implemented in this stage.
