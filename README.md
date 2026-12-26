
<div align="center">

# 🍅 Tomato Live

### Real-Time Food Delivery Backend | Async Dispatch | Rider Tracking

[![LIVE API](https://img.shields.io/badge/🚀_LIVE_API-OPEN-16A34A?style=for-the-badge)](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io)

[![Health Check](https://img.shields.io/badge/Health-Check-2ea44f?style=for-the-badge)](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health)
[![GitHub](https://img.shields.io/badge/GitHub-Repository-181717?style=for-the-badge&logo=github)](https://github.com/adityahogade/tomato-live)

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.x-brightgreen?logo=springboot)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Neon-4169E1?logo=postgresql)
![Redis](https://img.shields.io/badge/Redis-Upstash-DC382D?logo=redis)
![Docker](https://img.shields.io/badge/Docker-Containerized-2496ED?logo=docker)
![Azure](https://img.shields.io/badge/Cloud-Azure-0078D4?logo=microsoftazure)

**India AI Open · Round 2 · Software Engineer (Backend)**

[Live Application](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io) · [Health](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health) · [GitHub](https://github.com/adityahogade/tomato-live)

</div>

---

## 📌 Project Overview

**Tomato Live** is a backend system for a food-delivery platform designed to handle high-volume order processing, asynchronous rider dispatch, real-time location tracking, payment verification, and AI-powered customer support.

The challenge targets a city handling **50,000 orders per day**.

The system follows a modular monolithic architecture using Spring Boot. Order creation and rider dispatch are separated: dispatch runs asynchronously instead of blocking the order API request.

## 🎯 Core Features

| Module | Features |
|---|---|
| M1 – Authentication | JWT authentication, role-based access, input validation |
| M2 – Order Management | Order lifecycle, state transitions, idempotent order creation |
| M3 – Rider Location | Location updates, geo queries, offline detection |
| M4 – Smart Dispatch | Nearest rider selection, offer expiry, concurrency-safe assignment |
| M5 – Live Tracking | Real-time rider location, order status, ETA updates |
| M6 – Payments | Signed webhook verification, replay protection, idempotency |
| M7 – AI Support | Order-aware support and delay classification |

## 🏗️ System Architecture

```mermaid
flowchart TB
    subgraph Clients
        C[Customer]
        R[Restaurant]
        Y[Rider]
        A[Admin]
        E[Evaluator]
    end

    subgraph Backend["Tomato Live - Spring Boot"]
        API[REST API]
        AUTH[JWT Authentication]
        ORDER[Order Module]
        PAYMENT[Payment Module]
        LOCATION[Location Module]
        DISPATCH[Async Dispatch Worker]
        TRACK[Real-Time Tracking - SSE]
        AI[AI Support Module]
        ADMIN[Admin and Evaluation APIs]
    end

    DB[(Neon PostgreSQL)]
    REDIS[(Upstash Redis)]

    C --> API
    R --> API
    Y --> API
    A --> API
    E --> API

    API --> AUTH
    AUTH --> ORDER
    AUTH --> PAYMENT
    AUTH --> LOCATION
    AUTH --> TRACK
    AUTH --> AI
    AUTH --> ADMIN

    ORDER --> DB
    ORDER --> DISPATCH
    DISPATCH --> REDIS
    DISPATCH --> DB
    LOCATION --> REDIS
    LOCATION --> DB
    TRACK --> REDIS
    TRACK --> DB
    PAYMENT --> DB
    AI --> DB
```

## 🔄 Order Dispatch Workflow

```mermaid
sequenceDiagram
    autonumber
    participant Customer
    participant API
    participant DB as PostgreSQL
    participant Worker as Dispatch Worker
    participant Redis
    participant Rider

    Customer->>API: Create Order
    API->>DB: Validate and Save Order
    DB-->>API: Order Created
    API-->>Customer: Order Response

    Note over API,Worker: Dispatch runs asynchronously

    API->>Worker: Schedule Dispatch
    Worker->>Redis: Find Nearby Available Riders
    Worker->>DB: Create Rider Offer

    Rider->>API: Fetch Available Offers
    Rider->>API: Accept Offer
    API->>DB: Validate Assignment and Capacity
    API-->>Rider: Assignment Result

    Note over Worker,Rider: Expired offers move to next eligible rider
```

## 📍 Real-Time Rider Tracking

```mermaid
sequenceDiagram
    participant Rider
    participant API
    participant Redis
    participant Customer

    loop Every 5 Seconds
        Rider->>API: Send Location Update
        API->>Redis: Update Rider Location
    end

    Customer->>API: Subscribe to Order Tracking (SSE)
    API-->>Customer: Initial Tracking Information
    Redis-->>API: Location Updates
    API-->>Customer: Real-Time Location and ETA
```

## 🔄 Order State Machine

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

Only valid transitions should be accepted by the backend. Cancellation must follow the implemented business rules.

Order creation supports the `Idempotency-Key` header to prevent duplicate orders when clients retry requests.

## 🔌 API Reference

All protected APIs require:

```http
Authorization: Bearer <JWT>
```

### Challenge APIs

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/orders` | Create an order |
| POST | `/api/orders/{id}/status` | Update order status |
| GET | `/api/orders/{id}` | Get order details |
| POST | `/api/riders/{id}/location` | Update rider location |
| GET | `/api/riders/{id}/offers` | Get rider offers |
| POST | `/api/riders/{id}/offers/{offerId}/accept` | Accept rider offer |
| GET | `/api/orders/{id}/track` | Track order using SSE |
| POST | `/api/eval/actors` | Generate evaluation actors |
| POST | `/api/payments/webhook` | Process payment webhook |
| POST | `/api/support/ask` | AI-powered order support |

### Authentication and Admin APIs

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/auth/register` | Public user registration |
| POST | `/api/auth/login` | User authentication |
| POST | `/api/auth/admin/register` | Protected admin registration |
| GET | `/api/admin/diagnostics/redis` | Admin Redis diagnostics |

**Note:** Admin registration is an additional provisioning endpoint, not an explicitly listed evaluator-required API.

## 🧪 Evaluation Actor API

The challenge requires an actor-generation endpoint.

**Endpoint:** `POST /api/eval/actors`

Example request:

```json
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
```

Expected response structure:

```json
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
```

The evaluation endpoint must be enabled through the environment flag expected by the application's configuration. Verify the exact variable name in the source code.

## 💳 Payment Webhook

**Endpoint:** `POST /api/payments/webhook`

Required header format:

```http
X-Signature: t=<unix-seconds>,v1=<hex-hmac>
```

Example request body:

```json
{
  "id": "payment-event-id",
  "type": "payment.succeeded",
  "data": {
    "order_id": "order-id",
    "amount": 499
  }
}
```

Signature calculation:

```text
signed_payload = "<timestamp>.<raw request body>"
signature = HMAC-SHA256(webhook_secret, signed_payload)
```

The challenge specifies the evaluator webhook secret:

```text
whsec_aiopen_r2_test
```

The implementation should:

- Verify the signature against the raw request body.
- Reject invalid signatures.
- Apply timestamp/replay protection.
- Process duplicate event IDs idempotently.
- Allow order progression only after successful payment verification.

Configure the secret using the exact environment variable read by the payment implementation. Never commit deployment secrets.

## 🔐 Admin Registration

Additional admin provisioning endpoint:

```http
POST /api/auth/admin/register
Content-Type: application/json
X-Admin-Registration-Secret: <ADMIN_REGISTRATION_SECRET>
```

Example body:

```json
{
  "email": "admin@example.com",
  "password": "<strong-password>",
  "role": "ADMIN"
}
```

The `ADMIN_REGISTRATION_SECRET` must be configured as a deployment secret. Public registration should not allow users to assign themselves the ADMIN role.

After provisioning, use:

```http
POST /api/auth/login
```

to obtain an admin JWT.

**Never publish real passwords, JWT secrets, database credentials, Redis credentials, or admin registration secrets.**

## ☁️ Deployment

The application is deployed using:

- **Azure Container Apps** – Application hosting
- **Neon PostgreSQL** – Relational database
- **Upstash Redis** – Fast location and coordination storage
- **Docker** – Containerization

### Live Deployment

| Resource | URL |
|---|---|
| Live API | [Open API](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io) |
| Health Check | [Check Health](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health) |
| API Documentation | [Open Docs](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/docs) |
| GitHub | [Source Code](https://github.com/adityahogade/tomato-live) |

*The health endpoint was verified to return HTTP 200. Confirm the live `/docs` route before relying on it.*

## 🧰 Technology Stack

| Component | Technology |
|---|---|
| Language | Java 21 |
| Backend | Spring Boot |
| Database | PostgreSQL |
| Database Hosting | Neon |
| Fast Coordination | Redis |
| Redis Hosting | Upstash |
| Authentication | JWT, BCrypt |
| API Documentation | OpenAPI |
| Real-Time Tracking | Server-Sent Events |
| Containerization | Docker |
| Cloud Hosting | Azure Container Apps |

## 🚀 Run Locally

### Prerequisites

- JDK 21
- Maven or Maven Wrapper
- PostgreSQL
- Redis

### 1. Clone the repository

```bash
git clone https://github.com/adityahogade/tomato-live.git
cd tomato-live
```

### 2. Configure environment variables

Configure your database, Redis, JWT, payment webhook, and admin bootstrap settings.

Use local/test credentials. Do not commit actual credentials.

### 3. Run the application

**Windows PowerShell**

```powershell
.\mvnw.cmd spring-boot:run
```

**Linux / macOS**

```bash
./mvnw spring-boot:run
```

### 4. Run tests

**Windows PowerShell**

```powershell
.\mvnw.cmd clean verify
```

**Linux / macOS**

```bash
./mvnw clean verify
```

Docker-dependent integration tests may require Docker Desktop or a compatible Docker engine. Skipped integration tests should not be treated as executed successfully.

### 5. Build Docker image

```bash
docker build -t tomato-live:local .
```

## 🧪 Important Test Scenarios

- Concurrent dispatch attempts for the same order.
- Multiple orders competing for rider capacity.
- Acceptance of expired rider offers.
- Two riders accepting the same order simultaneously.
- Duplicate order creation with the same idempotency key.
- Duplicate payment webhook events.
- Invalid payment signatures.
- Rider offline detection after 60 seconds.
- SSE tracking authorization and event delivery.

## 📁 Project Structure

```text
tomato-live/
├── src/
│   ├── main/
│   │   └── java/
│   │       └── Application modules and services
│   └── test/
│       └── Unit and integration tests
├── docs/
│   └── openapi.yaml
├── Dockerfile
├── pom.xml
└── README.md
```

---

<div align="center">

### 🍅 Tomato Live

**Built for India AI Open · Round 2 · 2026**

[🚀 Live API](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io) · [❤️ Health Check](https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health) · [⭐ GitHub](https://github.com/adityahogade/tomato-live)

</div>
