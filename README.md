::: {align="center"}
# 🍅 Tomato Live

![Animated
tagline](https://readme-typing-svg.demolab.com?font=Fira+Code&weight=600&size=20&pause=1000&color=E5533D&center=true&vCenter=true&width=760&lines=Async+Order+Dispatch;Real-Time+Rider+Tracking;Reliable+Spring+Boot+Backend)

[![Java
21](https://img.shields.io/badge/Java-21-orange?logo=openjdk)](https://www.oracle.com/java/)
[![Spring
Boot](https://img.shields.io/badge/Spring%20Boot-4.x-brightgreen?logo=springboot)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Neon-4169E1?logo=postgresql)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-Upstash-DC382D?logo=redis)](https://redis.io/)
[![Docker](https://img.shields.io/badge/Docker-Containerized-2496ED?logo=docker)](https://www.docker.com/)
[![Azure](https://img.shields.io/badge/Cloud-Azure%20Container%20Apps-0078D4?logo=microsoftazure)](https://azure.microsoft.com/products/container-apps)

**Order dispatch and live tracking backend**

India AI Open · Round 2 · Software Engineer (Backend)

[Repository](https://github.com/adityahogade/tomato-live) · [Live
API](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io)
· [Health
Check](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health)
· [API
Docs](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/docs)
:::1. Project overview
Tomato Live is a backend for a food-delivery platform designed around
reliable order processing, asynchronous rider dispatch, location
ingestion, real-time customer tracking, payment-webhook verification,
and order-aware AI support.

The challenge describes a city processing 50,000 orders per day. The
system is organized as one deployable application with clear backend
modules. Order creation and rider dispatch are separate operations:
dispatch work must be processed asynchronously rather than delaying the
order HTTP request.
2. Challenge requirements
  Requirement                         Expected behavior
  M1 --- Authentication               JWT authentication, CUSTOMER /
RESTAURANT / RIDER / ADMIN roles,
input validation, consistent error
responses

  M2 --- Order lifecycle              Legal state transitions,
cancellation rules, idempotent
order creation

  M3 --- Rider location               Frequent location ingestion,
efficient geo storage/query, riders
become offline after 60 seconds
without a ping

  M4 --- Dispatch                     Nearest eligible rider, radius
filtering, 30-second offer window,
next-rider retry, concurrency-safe
assignment and rider capacity

  M5 --- Live tracking                SSE or WebSocket updates with rider
location, order status, and
refreshed ETA

  M6 --- Payments                     Verify signed webhook, reject
forged/replayed events, process
events idempotently, accept the
order only after successful payment
M7 --- AI support                   Answer order-status and delay
questions from real order data;
classify delay reasons for
operations
The table describes the challenge contract. Refer to the
implementation and tests for the exact behavior currently available in
the deployed revision.

3. Live deployment
  Item                                Value
  API base URL                        https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io

  Health                              https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health

  OpenAPI / Swagger UI                https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/docs
Source                              https://github.com/adityahogade/tomato-live
The API is deployed on Azure Container Apps. PostgreSQL is hosted on
Neon and Redis is hosted on Upstash.
4. Architecture
```mermaid
flowchart TB
    subgraph Clients
      C[Customer]
      R[Restaurant]
      Y[Rider]
      A[Admin]
      E[Evaluator]
    end

    subgraph App["Tomato Live · Spring Boot application"]
      G[REST API]
      SEC[JWT Authentication & Role Authorization]
      ORD[Order Module]
      PAY[Payment Webhook Module]
      LOC[Location Module]
      DSP[Async Dispatch Worker]
      RT[Realtime Tracking · SSE]
      AI[AI Support Module]
      ADM[Admin & Evaluation Hooks]
    end

    PG[(Neon PostgreSQL)]
    RD[(Upstash Redis)]

    C --> G
    R --> G
    Y --> G
    A --> G
    E --> G
    G --> SEC
    SEC --> ORD
    SEC --> PAY
    SEC --> LOC
    SEC --> RT
    SEC --> AI
    SEC --> ADM
    ORD --> PG
    ORD --> DSP
    DSP --> RD
    DSP --> PG
    LOC --> RD
    LOC --> PG
    RT --> RD
    RT --> PG
    PAY --> PG
    AI --> PG
```
Order-to-rider sequence
```mermaid
sequenceDiagram
    autonumber
    participant Customer
    participant API
    participant DB as PostgreSQL
    participant Worker as Async Dispatch Worker
    participant Redis
    participant Rider

    Customer->>API: POST /api/orders + Idempotency-Key
    API->>DB: Validate and persist order/payment state
    DB-->>API: Persisted order
    API-->>Customer: Order response
    Note over API,Worker: Dispatch is asynchronous; not executed in the request thread
    API->>Worker: Enqueue/schedule dispatch after order becomes READY
    Worker->>Redis: Find nearby active riders
    Worker->>DB: Create time-limited offer safely
    Rider->>API: GET /api/riders/{id}/offers
    Rider->>API: POST /api/riders/{id}/offers/{offerId}/accept
    API->>DB: Atomically validate offer, order assignment and capacity
    API-->>Rider: Acceptance result
    Note over Worker,Rider: Expired or declined offer advances to the next eligible rider
```
Location and tracking sequence
```mermaid
sequenceDiagram
    participant Rider
    participant LocationAPI
    participant Redis
    participant Tracking as SSE endpoint
    participant Customer

    loop Every 5 seconds
      Rider->>LocationAPI: POST /api/riders/{id}/location
      LocationAPI->>Redis: Update latest geo position and last-seen time
    end
    Customer->>Tracking: GET /api/orders/{id}/track
    Tracking-->>Customer: Initial order/tracking snapshot
    Redis-->>Tracking: Location/status changes
    Tracking-->>Customer: SSE tracking events and ETA updates
    Note over Redis: Rider is considered offline after 60 seconds without a ping
```
5. Order state machine
The challenge's normal delivery lifecycle is:
```mermaid
stateDiagram-v2
    [*] --> PLACED
    PLACED --> ACCEPTED
    ACCEPTED --> READY
    READY --> PICKED_UP
    PICKED_UP --> DELIVERED
    PLACED --> CANCELLED
    ACCEPTED --> CANCELLED
```
Only transitions permitted by the backend's state-transition rules
should be accepted. Invalid transitions must return the application's
consistent error response. Cancellation eligibility must follow the
implemented business rules.

Order creation accepts an Idempotency-Key header. Clients should reuse
the same key when retrying the same logical request.
6. API reference
All protected endpoints require:
Authorization: Bearer <JWT>
Challenge-required API contract
  Method                  Endpoint                                     Purpose
  POST                  /api/orders                                Create an order;
requires
Idempotency-Key

  POST                  /api/orders/{id}/status                    Apply an allowed order
status transition

  GET                   /api/orders/{id}                           Retrieve order details

  POST                  /api/riders/{id}/location                  Ingest rider location

  POST                  /api/riders/{id}/offers/{offerId}/accept   Accept a rider offer

  GET                   /api/riders/{id}/offers                    List offers for a rider

  GET                   /api/orders/{id}/track                     Subscribe to order
tracking via SSE

  POST                  /api/eval/actors                           Create evaluation
actors

  POST                  /api/payments/webhook                      Receive signed payment
events
POST                  /api/support/ask                           Ask order-aware AI
support
Authentication and administration
  Method                  Endpoint                         Purpose
  POST                  /api/auth/register             Public registration for
permitted roles

  POST                  /api/auth/login                Authenticate and
receive JWT

  POST                  /api/auth/admin/register       Protected admin
bootstrap registration
GET                   /api/admin/diagnostics/redis   ADMIN-only Redis
diagnostics
The admin bootstrap route is an additional provisioning endpoint. It is
not one of the evaluator's explicitly listed required hooks.
Order creation example
POST /api/orders
Authorization: Bearer <CUSTOMER_JWT>
Idempotency-Key: order-request-unique-001
Content-Type: application/json
Use the request schema in the OpenAPI document for the exact order
payload. Order responses include the required id, status, and
total fields.
Evaluation actor hook
The evaluator contract is:
POST /api/eval/actors
Content-Type: application/json
{
  "riders": 100,
  "restaurants": 5,
  "customers": 20,
  "near": {
    "lat": 18.5204,
    "lng": 73.8567
  },
  "rider_capacity": 2
}
Expected response shape:
{
  "riders": [
    {
      "id": "generated-rider-id",
      "token": "generated-rider-jwt",
      "capacity": 2
    }
  ],
  "restaurants": [
    {
      "id": "generated-restaurant-id",
      "token": "generated-restaurant-jwt"
    }
  ],
  "customers": [
    {
      "id": "generated-customer-id",
      "token": "generated-customer-jwt"
    }
  ]
}
The evaluator requires this hook to be enabled by an environment flag on
the deployment. Set the exact flag name and value expected by this
codebase after checking its configuration; do not guess the variable
name. Keep this hook inaccessible or disabled outside the intended
evaluation environment where appropriate.
Payment webhook contract
The evaluator sends:
POST /api/payments/webhook
Content-Type: application/json
X-Signature: t=<unix-seconds>,v1=<hex-hmac>
Body:
{
  "id": "payment-event-id",
  "type": "payment.succeeded",
  "data": {
    "order_id": "order-id",
    "amount": 499
  }
}
Signature calculation required by the challenge:
signed_payload = "<timestamp>.<raw request body>"
signature = HMAC-SHA256(webhook_secret, signed_payload)
The deployment webhook secret required for evaluator-signed events is:
whsec_aiopen_r2_test
Configure it using the environment variable name read by the payment
webhook implementation. Do not commit the secret to source control. The
handler should validate the signature against the raw request body,
enforce the timestamp/replay policy, and process the event idempotently
using the event ID. Only a verified successful payment should permit the
corresponding order to proceed.
Admin registration API
The additional admin bootstrap endpoint is:
POST /api/auth/admin/register
Content-Type: application/json
X-Admin-Registration-Secret: <ADMIN_REGISTRATION_SECRET>
Example body:
{
  "email": "admin@example.com",
  "password": "<strong-password>",
  "role": "ADMIN"
}
The server-side ADMIN_REGISTRATION_SECRET must be configured as a
deployment secret. Public registration must not allow a user to
self-select the ADMIN role. After provisioning, use
POST /api/auth/login to obtain the admin JWT.

Never publish the bootstrap secret, JWT secret, database password,
Redis password, or a real admin password in this repository.
7. Configuration
The deployment uses environment-based configuration. The following are
known runtime configuration keys from the deployment setup:
  Variable                            Purpose
  DB_URL                            PostgreSQL JDBC URL

  DB_USERNAME                       PostgreSQL username

  DB_PASSWORD                       PostgreSQL password

  JWT_SECRET                        JWT signing secret

  REDIS_HOST                        Redis hostname

  REDIS_PORT                        Redis port

  REDIS_USERNAME                    Redis username

  REDIS_PASSWORD                    Redis password
ADMIN_REGISTRATION_SECRET         Secret for the admin bootstrap
endpoint
The evaluator also requires the payment webhook secret
whsec_aiopen_r2_test and an enabled evaluation-actors feature flag.
Confirm the exact environment-variable names in the source
configuration before setting them. Do not assume that the variable
names are the same as the challenge's conceptual labels.
8. Technology stack
  Component                        Technology
  Language                         Java 21
Backend framework                Spring Boot
Relational persistence           PostgreSQL (Neon)
Geospatial / fast coordination   Redis (Upstash)
Authentication                   JWT and BCrypt
API documentation                OpenAPI
Realtime updates                 Server-Sent Events (SSE)
Container                        Docker
Hosting                          Azure Container Apps
9. Run locally
Prerequisites
- JDK 21
- Maven (or Maven Wrapper)
- PostgreSQL
- Redis
Steps
git clone https://github.com/adityahogade/tomato-live.git
cd tomato-live
Configure the required environment variables for your local PostgreSQL,
Redis, JWT, payment webhook, and admin bootstrap setup. Never commit
actual credentials.

Run on macOS/Linux:
./mvnw spring-boot:run
Run on Windows PowerShell:
.\mvnw.cmd spring-boot:run
Run verification:
./mvnw clean verify
Windows:
.\mvnw.cmd clean verify
Build the Docker image:
docker build -t tomato-live:local .
10. Tests and engineering notes
Run the Maven verification command before submitting changes.
Docker-dependent integration tests may require Docker Desktop / a
compatible Docker engine. A skipped container test is not the same as a
passing execution of that integration scenario.

For the challenge's concurrency requirements, important scenarios to
validate include:
- Two workers attempting to dispatch the same READY order.
- Two orders competing for the last available unit of rider capacity.
- A rider accepting an expired offer.
- Two riders accepting offers for the same order concurrently.
- Duplicate order requests with the same idempotency key.
- Duplicate payment webhook event IDs and invalid signatures.
- Rider location freshness and offline transition after 60 seconds.
- Customer SSE subscription authorization and event delivery.
11. Repository structure
tomato-live/
├── src/
│   ├── main/
│   │   └── java/          # Application modules and services
│   └── test/              # Unit and integration tests
├── docs/
│   └── openapi.yaml       # API contract
├── Dockerfile             # Container build
├── pom.xml                # Maven build configuration
└── README.md
::: {align="center"}
**Tomato Live · India AI Open 2026 · Round 2**

[GitHub Repository](https://github.com/adityahogade/tomato-live) · [Live
API](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io)
· [Health
Check](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health)
:::
