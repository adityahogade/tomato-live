# Tomato Live

Tomato Live is a Java 21 / Spring Boot 4.2.1 REST backend using PostgreSQL, Redis,
Spring Security/JWT, and server-sent events. It supports authenticated order
management, asynchronous rider dispatch, live tracking, signed payment callbacks,
and evidence-grounded customer support. Its JPA model validates the existing
12-table `public` schema; the application does not create or migrate database tables.

## Architecture

- PostgreSQL is the source of truth for users, orders, payment records, dispatch
  offers, assignments, outbox events, idempotency, and webhook events.
- Redis stores rider GEO locations and heartbeats and distributes tracking events
  between application instances.
- Spring scheduled workers process dispatch outbox events and expire offers.
- The support assistant fetches facts from existing repositories/services and renders
  answers deterministically; an optional AI provider classifies the question topic but
  does not generate order facts or answer text.
- Actuator health/readiness probes are exposed without sensitive health details.

No cloud deployment or public service URL is included with this repository.

## Database configuration

Set the following environment variables before starting the application:

| Variable | Description |
| --- | --- |
| `DB_URL` | PostgreSQL JDBC URL for `neondb`; use Neon SSL parameters, for example `jdbc:postgresql://<neon-host>/neondb?sslmode=require&channel_binding=require` |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `REDIS_HOST` | Redis hostname |
| `REDIS_PORT` | Redis port |
| `REDIS_USERNAME` | Redis username; use an empty value when not required |
| `REDIS_PASSWORD` | Redis password; use an empty value when not required |
| `JWT_SECRET` | Random signing secret of at least 32 UTF-8 bytes |
| `ADMIN_REGISTRATION_SECRET` | One-time bootstrap secret required to register the first administrator |
| `PAYMENT_WEBHOOK_SECRET` | Provider HMAC-SHA256 signing secret |
| `EVAL_MODE` | Enables the public evaluation-actor endpoint; defaults to `false` |
| `SUPPORT_AI_API_KEY` | Optional topic-classification provider key; empty disables the provider |
| `SUPPORT_AI_MODEL` | Optional topic-classification model |
| `SUPPORT_AI_BASE_URL` | Optional OpenAI-compatible chat-completions URL |
| `SUPPORT_AI_TIMEOUT` | Optional provider timeout |
| `RIDER_NEARBY_RADIUS_KM` | Maximum dispatch search radius in kilometers |

Use `.env.example` as a placeholder reference. Do not commit `.env` or put credentials
in source control. The application uses HikariCP with a small development pool and
Hibernate `ddl-auto=validate`; it will fail at startup if the schema does not match.
Generate a signing secret locally (for example, `openssl rand -base64 48`) and keep it
outside source control.

## Authentication

`POST /api/auth/register` accepts an email, password (12–72 UTF-8 bytes), and role.
Public registration cannot create `ADMIN` users. To create the first administrator,
send the same request body with `role: "ADMIN"` to `POST /api/auth/admin/register`
and provide `X-Admin-Registration-Secret` using the `ADMIN_REGISTRATION_SECRET`
environment variable. The endpoint is disabled when the variable is unset and cannot
be used again after an administrator exists. `POST /api/auth/login` authenticates an
active user (including administrators) and returns a short-lived signed Bearer token.
Other API requests require that token; method-level role checks are enabled for
role-protected endpoints.

## Challenge API contract

The challenge-facing endpoints and access rules are:

| Method and path | Access | Purpose |
| --- | --- | --- |
| `POST /api/orders` | CUSTOMER JWT | Create an order; requires `Idempotency-Key` |
| `POST /api/orders/{id}/status` | JWT; role and ownership checked | Advance or cancel an order |
| `POST /api/riders/{id}/location` | RIDER JWT | Update the caller's Redis location |
| `POST /api/riders/{id}/offers/{offerId}/accept` | RIDER JWT | Accept an unexpired offer |
| `GET /api/orders/{id}` | JWT; ownership checked | Retrieve an order |
| `GET /api/orders/{id}/track` | JWT; ownership checked | Subscribe to order SSE events |
| `POST /api/eval/actors` | Public only when `EVAL_MODE=true` | Provision stable evaluation actors |
| `GET /api/riders/{id}/offers` | RIDER JWT | List the caller's pending offers |
| `POST /api/payments/webhook` | Public to JWT; valid provider signature required | Process payment events |
| `POST /api/support/ask` | CUSTOMER or ADMIN JWT | Ask an evidence-grounded order question |
| `GET /docs` | Public | Retrieve the OpenAPI YAML document |

The complete request, response, status-code, and schema descriptions are in
[`docs/openapi.yaml`](docs/openapi.yaml), available at `/docs` when the application is
running.

### Evaluation actors

Keep `EVAL_MODE=false` in production unless the challenge evaluator requires actor
provisioning. The default is disabled. When enabled, submit the required actor counts,
coordinates, and rider capacity:

```http
POST /api/eval/actors
Content-Type: application/json
```

```json
{
  "riders": 10,
  "restaurants": 2,
  "customers": 5,
  "near": { "lat": 18.5204, "lng": 73.8567 },
  "rider_capacity": 2
}
```

The response contains `riders`, `restaurants`, and `customers` arrays. Each actor has
an `id` and signed JWT `token`; rider entries also include `capacity`. Actor rows use
stable role-and-slot identities, so repeated calls reuse persisted actors instead of
creating duplicates. The endpoint serializes concurrent provisioning with a PostgreSQL
advisory transaction lock, initializes rider GEO locations and heartbeats in Redis,
and issues tokens through the same JWT configuration used by normal authentication.
Invalid values return `400`; a disabled endpoint returns `404`.

```json
{
  "riders": [{ "id": "<rider-id>", "token": "<jwt>", "capacity": 2 }],
  "restaurants": [{ "id": "<restaurant-id>", "token": "<jwt>" }],
  "customers": [{ "id": "<customer-id>", "token": "<jwt>" }]
}
```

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

## Live order tracking

| Endpoint | Access |
| --- | --- |
| `GET /api/orders/{id}/track` | The order's customer, assigned rider, associated restaurant, or ADMIN |

The endpoint returns `text/event-stream`. It first sends an `ORDER_STATUS` snapshot with
the current persisted status and, when assigned, assignment and rider IDs. Later frames
may include `ORDER_STATUS`, `RIDER_LOCATION`, or `HEARTBEAT`; `ETA_UPDATE` is reserved
for a future reliable ETA source and is not emitted today. Rider coordinates come from
the validated rider location update and are not persisted to PostgreSQL for tracking.

The event data uses a common envelope:

```text
event: RIDER_LOCATION
data: {"event":"RIDER_LOCATION","order_id":"<order-uuid>","timestamp":"2026-01-01T12:00:00Z","data":{"latitude":18.123,"longitude":74.123}}
```

Tracking updates and order status events are distributed through Redis Pub/Sub on
`tomato:tracking:events`, so active streams are delivered across application instances.
Streams and events are not stored for replay. On reconnect, the client receives a fresh
initial snapshot and can miss changes that occurred while disconnected. The server
sends heartbeat frames every `app.tracking.heartbeat-interval` (default `15s`) and closes
connections after `app.tracking.connection-timeout` (default `30m`), and when an order
becomes `DELIVERED` or `CANCELLED`. Clients should close their source after either
terminal status.

Browsers' native `EventSource` cannot set a Bearer authorization header. A compatible
EventSource client/polyfill that supports request headers can use the existing JWT:

```javascript
import { EventSourcePolyfill } from "event-source-polyfill";

const source = new EventSourcePolyfill(
  `https://api.example.com/api/orders/${orderId}/track`,
  { headers: { Authorization: `Bearer ${jwt}` } }
);

source.addEventListener("ORDER_STATUS", (message) => {
  const event = JSON.parse(message.data);
  console.log("Order status:", event.data.status);
  if (["DELIVERED", "CANCELLED"].includes(event.data.status)) source.close();
});
source.addEventListener("RIDER_LOCATION", (message) => {
  const event = JSON.parse(message.data);
  console.log("Rider location:", event.data.latitude, event.data.longitude);
});
source.addEventListener("HEARTBEAT", () => {});
source.onerror = (error) => console.error("Tracking stream interrupted", error);
```

The EventSource client reconnects automatically after transient disconnects. Since the
API does not retain an event history, reconnection starts with a current snapshot rather
than replaying missed frames. Missing orders return `404`, requests without valid
authentication return `401`, and authenticated users without access return `403`.
OpenAPI details are in [`docs/openapi.yaml`](docs/openapi.yaml).

## Payment webhook

The provider calls `POST /api/payments/webhook` without a user JWT; this route is
authenticated by its signature. Set `PAYMENT_WEBHOOK_SECRET` in the environment (never
in source control). The signature header is exactly
`X-Signature: t=<unix_seconds>,v1=<64-hex-character-hmac>`. The HMAC is SHA-256 using
the configured secret over the timestamp text, a period, and the original request-body
bytes: `<timestamp>.<raw_request_body>`. The default timestamp tolerance is five minutes,
configurable with `app.payment.webhook.tolerance`; stale and too-far-future timestamps
are rejected.

Only `payment.succeeded` is currently supported. Its body must contain `id`, `type`,
`data.order_id`, and `data.amount`; the amount must exactly match the stored payment
amount. A pending payment becomes `SUCCEEDED`; the order keeps its existing status
because the current order state machine defines no payment-specific status transition.
Events are inserted into the existing `webhook_events` table and the unique provider
event ID makes duplicate and concurrent deliveries idempotent. Insertion, payment
update, and `processed_at` are one transaction; failed processing rolls back the event.

Success returns HTTP `200` with `{"status":"processed"}` or
`{"status":"duplicate"}`. Invalid signatures return `401`; malformed bodies return
`400`; missing orders/payments return `404`; amount or payment-state conflicts return
`409`; unsupported event types return `422`. Errors use the existing `{"error":"..."}`
response shape.

For a local request, use an existing order with a pending payment. Set the secret in
your shell; this example computes the signature over the exact body bytes without a
trailing newline:

```bash
body='{"id":"evt_local_001","type":"payment.succeeded","data":{"order_id":"<order-uuid>","amount":50000}}'
timestamp=$(date +%s)
signature=$(printf '%s.%s' "$timestamp" "$body" |
  openssl dgst -sha256 -hmac "$PAYMENT_WEBHOOK_SECRET" -hex | awk '{print $2}')
curl -X POST http://localhost:8080/api/payments/webhook \
  -H 'Content-Type: application/json' \
  -H "X-Signature: t=$timestamp,v1=$signature" \
  --data-binary "$body"
```

OpenAPI details and the complete request/response shape are in
[`docs/openapi.yaml`](docs/openapi.yaml).

## AI-powered customer support

`POST /api/support/ask` requires a Bearer JWT for a `CUSTOMER` or `ADMIN`. Customers
can only ask about their own order; an order they do not own is reported with the same
`404` response as a missing order. The request uses the existing UUID order identifier:

```http
POST /api/support/ask
Authorization: Bearer <jwt>
Content-Type: application/json
```

```json
{
  "orderId": "8b6d2cc9-8f6b-48ce-aa09-e9bc8703d887",
  "question": "Where is my rider?"
}
```

The response is `{"answer":"..."}`. Answers are rendered from the persisted order
status and timestamps, chronological order events, payment record, active assignment,
and (for an available rider) a Redis location no older than the existing 60-second
freshness limit. Missing, stale, or unavailable location, missing payment data, and
unrecorded delay reasons are explicitly described as unverifiable. The application
does not infer a payment result from order status, claim a delay cause without an
explicit event, or report an ETA because no reliable ETA source currently exists.

An optional OpenAI-compatible endpoint classifies the question topic only. Its output
is restricted to a topic enum; it never supplies the answer or order facts. The support
tools are executed first, and deterministic application code renders the answer from
those results. The provider receives the question with email addresses and UUIDs
redacted, but no order, customer, payment, assignment, or location data. If credentials
are absent or the provider fails or times out, local keyword classification and the
same evidence-only answer renderer are used. Configure it through:

| Variable | Description | Default |
| --- | --- | --- |
| `SUPPORT_AI_API_KEY` | Optional provider key; leave empty to use local classification | empty |
| `SUPPORT_AI_MODEL` | Provider model used for topic classification | `gpt-4o-mini` |
| `SUPPORT_AI_BASE_URL` | OpenAI-compatible chat-completions URL | `https://api.openai.com/v1/chat/completions` |
| `SUPPORT_AI_TIMEOUT` | Provider request timeout | `5s` |

Example questions include “What is my order status?”, “Has my payment completed?”,
“Show my order timeline”, and “Why is my order delayed?”. Responses use actual stored
facts and explicitly identify information that cannot currently be verified.

## Run the application

Requirements: Java 21 and Maven 3.9 or later. The included Maven Wrapper uses Maven
3.10.2, so a separate Maven installation is optional.

Set the environment variables in the shell, then run:

```powershell
.\mvnw.cmd spring-boot:run
```

In bash-compatible shells, use `./mvnw spring-boot:run`.

## Docker

Build the production image from the project directory:

```powershell
docker build -t tomato-live:local .
```

Create a local `.env` file from `.env.example`, replace every placeholder with actual
values, and keep the file out of version control. The container expects a reachable
PostgreSQL database with the existing 12-table schema and a reachable Redis service;
the image does not provision either service or apply schema changes.

```powershell
docker run --rm --name tomato-live -p 8080:8080 --env-file .env tomato-live:local
```

Verify readiness at `http://localhost:8080/actuator/health/readiness` and API
documentation at `http://localhost:8080/docs`. For deployment, configure the same
environment variables through the hosting platform's secret/configuration store,
provide managed PostgreSQL and Redis endpoints, and keep `EVAL_MODE=false` unless
actor provisioning is explicitly required. No Docker Compose deployment stack or
cloud deployment is included.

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
retrieval/acceptance/expiry, concurrency guard behavior, and live order tracking.
Payment webhook signature handling and database-backed support answers are also
covered by the integration suite.
