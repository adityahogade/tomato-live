::: {align="center"}
# 🍅 Tomato Live

![Animated project
tagline](https://readme-typing-svg.demolab.com?font=Fira+Code&weight=600&size=20&pause=1000&color=E5533D&center=true&vCenter=true&width=760&lines=Reliable+Order+Processing;Asynchronous+Rider+Dispatch;Real-Time+SSE+Order+Tracking;Secure+Spring+Boot+Backend)

### Real-Time Food Delivery Backend · India AI Open 2026 --- Round 2

[![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)](https://www.oracle.com/java/)
[![Spring
Boot](https://img.shields.io/badge/Spring%20Boot-4.x-6DB33F?logo=springboot&logoColor=white)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Neon-4169E1?logo=postgresql&logoColor=white)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-Upstash-DC382D?logo=redis&logoColor=white)](https://redis.io/)
[![Docker](https://img.shields.io/badge/Docker-Containerized-2496ED?logo=docker&logoColor=white)](https://www.docker.com/)
[![Azure](https://img.shields.io/badge/Deployed-Azure%20Container%20Apps-0078D4?logo=microsoftazure&logoColor=white)](https://azure.microsoft.com/products/container-apps)

**A backend for reliable order processing, asynchronous rider dispatch,
live location tracking, secure payments, and order-aware AI support.**

[Live
API](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io)
· [Health
Check](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health)
· [Source Code](https://github.com/adityahogade/tomato-live)
:::✨ Overview
Tomato Live is a production-oriented food-delivery backend built for the
India AI Open 2026 --- Round 2 Software Engineer (Backend)
challenge.

It exposes REST APIs for customers, restaurants, riders, and
administrators. Order creation is kept separate from rider assignment:
dispatch work is handled asynchronously, while Redis supports fast
rider-location and coordination operations. Customers can follow an
order through a Server-Sent Events (SSE) stream.
What it covers
- Role-based authentication --- CUSTOMER, RESTAURANT, RIDER, and
  ADMIN using JWT.
- Order lifecycle --- controlled status transitions and idempotent
  order creation.
- Rider location --- location updates and online/offline tracking
  with Redis.
- Async dispatch --- rider offers, expiry handling, capacity
  checks, and assignment safety.
- Live tracking --- SSE events for order and rider updates.
- Payment webhook --- signed webhook verification.
- AI support --- support responses grounded in order information.
- Admin operations --- protected administrative endpoints and
  Redis diagnostics.
🚀 Live Deployment
  Resource                            URL
  Live API base URL                   Open Tomato Live API

  Health endpoint                     Check service
health

  API documentation                   /docs
OpenAPI specification in repository [openapi.yaml](docs/openapi.yaml)
The API base URL and health endpoint are deployed on Azure Container
Apps. If the interactive /docs route is not enabled in the deployed
revision, use the checked-in OpenAPI specification at
docs/openapi.yaml.

🧱 Technology Stack
  Layer                               Technology
  Language & runtime                  Java 21

  Backend framework                   Spring Boot

  API style                           REST

  Authentication                      JWT, BCrypt password hashing,
role-based authorization

  Primary database                    PostgreSQL (Neon)

  Fast coordination / location        Redis (Upstash)

  API contract                        OpenAPI

  Packaging                           Docker
Cloud deployment                    Azure Container Apps
🏛️ System Design
High-level architecture
```mermaid
flowchart TB
    C[Customer Client]
    R[Restaurant Client]
    D[Rider Client]
    A[Admin Client]

    API[Spring Boot REST API]
    AUTH[JWT Authentication & RBAC]
    ORDER[Order Service]
    DISPATCH[Async Dispatch Processing]
    LOCATION[Rider Location Service]
    TRACK[SSE Tracking Service]
    PAYMENT[Payment Webhook Handler]
    SUPPORT[AI Support Service]

    DB[(Neon PostgreSQL)]
    REDIS[(Upstash Redis)]

    C --> API
    R --> API
    D --> API
    A --> API

    API --> AUTH
    AUTH --> ORDER
    AUTH --> LOCATION
    AUTH --> TRACK
    AUTH --> PAYMENT
    AUTH --> SUPPORT

    ORDER --> DB
    ORDER --> DISPATCH
    DISPATCH --> REDIS
    DISPATCH --> DB
    LOCATION --> REDIS
    LOCATION --> DB
    TRACK --> REDIS
    TRACK --> DB
    PAYMENT --> DB
    SUPPORT --> DB
```
Order and dispatch flow
```mermaid
sequenceDiagram
    autonumber
    participant Customer
    participant API as Spring Boot API
    participant DB as PostgreSQL
    participant Queue as Async Dispatch
    participant Redis
    participant Rider

    Customer->>API: POST /api/orders + Idempotency-Key
    API->>DB: Validate and persist order
    DB-->>API: Created order
    API-->>Customer: Order response
    Note over API,Queue: Dispatch is not performed in the order HTTP request
    API->>Queue: Schedule dispatch work
    Queue->>Redis: Find eligible nearby riders
    Queue->>DB: Create rider offer / reserve assignment safely
    Rider->>API: GET /api/riders/{id}/offers
    Rider->>API: POST /api/riders/{id}/offers/{offerId}/accept
    API->>DB: Validate offer, rider capacity, and assignment
    API-->>Rider: Acceptance result
```
Live tracking flow
```mermaid
sequenceDiagram
    participant Rider
    participant API as Location API
    participant Redis
    participant Stream as SSE Tracking
    participant Customer

    Rider->>API: POST /api/riders/{id}/location
    API->>Redis: Update latest rider position
    Redis-->>Stream: Publish tracking update
    Customer->>Stream: GET /api/orders/{id}/track
    Stream-->>Customer: Initial order snapshot
    Stream-->>Customer: Rider location / status updates
```
Important design decisions
1. Idempotent order creation: clients send an Idempotency-Key
   with order creation so retries can be handled without creating
   duplicate orders.
2. Asynchronous dispatch: rider discovery and offer processing are
   kept out of the order-creation HTTP request path.
3. Safe assignment: assignment and acceptance must preserve rider
   capacity and prevent multiple riders from being assigned to the same
   order.
4. Redis for fast-changing data: rider location and coordination
   data use Redis rather than making every location read a relational
   database operation.
5. SSE for one-way live updates: the customer receives order
   snapshots and subsequent tracking events over a streaming HTTP
   connection.
6. JWT + RBAC: protected endpoints authorize the caller according
   to the authenticated role and resource ownership.
🔐 Authentication & Admin Bootstrap
Supported roles
  Role           Purpose
  CUSTOMER     Create and track own orders
RESTAURANT   Manage restaurant-side order progress
RIDER        Send location updates and respond to offers
ADMIN        Access protected administrative operations
Main authentication endpoints
  Method   Endpoint               Purpose
  POST   /api/auth/register   Register a permitted public account
POST   /api/auth/login      Authenticate and receive a JWT
GET    /api/auth/me         Get the authenticated account

Public registration does not allow a caller to self-assign the
ADMIN role.
Protected admin registration endpoint
A separate bootstrap endpoint is available to provision the first
administrator:
POST /api/auth/admin/register
Content-Type: application/json
X-Admin-Registration-Secret: <ADMIN_REGISTRATION_SECRET>
Request body:
{
  "email": "admin@example.com",
  "password": "<strong-password>",
  "role": "ADMIN"
}
The endpoint requires the X-Admin-Registration-Secret header. The
matching server-side value is configured through the
ADMIN_REGISTRATION_SECRET environment variable. The password is
validated and stored using the application's password-hashing flow.

Security notes
- Never commit the registration secret, JWT secret, database password,
  Redis password, or real account password.
- Configure ADMIN_REGISTRATION_SECRET as a deployment secret, not as
  a plain-text value in source control.
- Use the normal POST /api/auth/login endpoint to sign in after the
  admin account has been provisioned.
- Send the returned access token as Authorization: Bearer <token>
  when calling protected admin endpoints.
- Do not expose a production admin password in this README or in a
  public issue.
Admin registration example
curl -X POST "$BASE_URL/api/auth/admin/register" \
  -H "Content-Type: application/json" \
  -H "X-Admin-Registration-Secret: $ADMIN_REGISTRATION_SECRET" \
  -d '{
    "email": "admin@example.com",
    "password": "replace-with-a-strong-password",
    "role": "ADMIN"
  }'
The BASE_URL and ADMIN_REGISTRATION_SECRET values should be supplied
through your local environment or deployment secret manager.
📡 API Reference
The following are the main challenge-facing routes. Protected routes
require a valid Bearer JWT and the appropriate role/ownership
authorization.
  Area              Method            Endpoint                                     Description
  Authentication    POST            /api/auth/register                         Public account
registration

  Authentication    POST            /api/auth/login                            Login and issue JWT

  Authentication    GET             /api/auth/me                               Current
authenticated actor

  Admin bootstrap   POST            /api/auth/admin/register                   Register ADMIN with
bootstrap secret

  Evaluation        POST            /api/eval/actors                           Evaluation actor
provisioning hook

  Orders            POST            /api/orders                                Create order; send
Idempotency-Key

  Orders            GET             /api/orders/{id}                           Fetch order details

  Orders            POST            /api/orders/{id}/status                    Update order status

  Riders            POST            /api/riders/{id}/location                  Submit rider
location

  Riders            GET             /api/riders/{id}/location                  Read rider location

  Dispatch          GET             /api/riders/{id}/offers                    List rider offers

  Dispatch          POST            /api/riders/{id}/offers/{offerId}/accept   Accept an offer

  Tracking          GET             /api/orders/{id}/track                     Stream live order
tracking using SSE

  Payments          POST            /api/payments/webhook                      Receive signed
payment webhook

  Support           POST            /api/support/ask                           Ask order-aware
support
Admin             GET             /api/admin/diagnostics/redis               Check Redis
connectivity (ADMIN
access)
For request/response schemas and additional details, refer to
[openapi.yaml](docs/openapi.yaml).
🧪 Local Setup
Prerequisites
- Java 21
- Maven (or the included Maven wrapper)
- PostgreSQL
- Redis
Run locally
# 1. Clone the repository
git clone https://github.com/adityahogade/tomato-live.git
cd tomato-live

# 2. Configure your environment variables
# Set DB_URL, DB_USERNAME, DB_PASSWORD, JWT_SECRET,
# REDIS_HOST, REDIS_PORT, REDIS_USERNAME, REDIS_PASSWORD.
# Also configure ADMIN_REGISTRATION_SECRET for admin bootstrap.

# 3. Start the application
./mvnw spring-boot:run
On Windows PowerShell, use:
.\mvnw.cmd spring-boot:run
The application uses environment-based configuration. Do not place real
credentials in committed configuration files.
Build and test
./mvnw clean verify
On Windows:
.\mvnw.cmd clean verify
Docker image build:
docker build -t tomato-live:local .
☁️ Deployment
The production API is containerized with Docker and deployed to Azure
Container Apps. PostgreSQL is hosted on Neon and Redis is hosted on
Upstash.

Runtime configuration is supplied through environment variables and
deployment secrets. The container listens on port 8080.
📁 Repository Guide
tomato-live/
├── src/
│   ├── main/
│   │   └── java/          # Spring Boot application source
│   └── test/              # Unit and integration tests
├── docs/
│   └── openapi.yaml       # OpenAPI contract
├── Dockerfile             # Multi-stage container build
├── pom.xml                # Maven dependencies and build
└── README.md
🔒 Configuration Reference
Set these values in your local environment or cloud secret manager:
  Variable                            Purpose
  DB_URL                            PostgreSQL JDBC connection URL

  DB_USERNAME                       PostgreSQL username

  DB_PASSWORD                       PostgreSQL password

  JWT_SECRET                        JWT signing secret

  REDIS_HOST                        Redis hostname

  REDIS_PORT                        Redis port

  REDIS_USERNAME                    Redis username, if required by
provider

  REDIS_PASSWORD                    Redis password
ADMIN_REGISTRATION_SECRET         Secret required by admin bootstrap
endpoint
Do not add actual values to this table or commit .env files containing
secrets.
🧭 Challenge Scope
The implementation is organized around the challenge's core backend
concerns:
- Authentication for four actor roles.
- Order state management and idempotency.
- Rider location ingestion and stale/offline handling.
- Queue-driven dispatch, offer expiry, and capacity-safe acceptance.
- Live order tracking.
- Signed payment webhook processing.
- AI-assisted, order-aware support.
The repository's tests and OpenAPI contract are the source of truth for
the exact implemented behavior. The diagrams above describe the
service-level flow rather than every internal class or database
transaction.
::: {align="center"}
**Built for India AI Open 2026 --- Round 2**

[Repository](https://github.com/adityahogade/tomato-live) · [Live
API](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io)
·
[Health](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health)
:::
