
# Tomato Live — System Architecture

## 1. Project Overview

Tomato Live is a food delivery backend built with Java and Spring Boot. It is designed to support high-volume order processing, asynchronous rider assignment, real-time delivery tracking, secure payments, and AI-powered customer support.

The system follows a modular backend architecture within a single deployable application.

### Key capabilities

- JWT-based authentication and role-based authorization.
- Order creation with idempotency protection.
- Order lifecycle and status transition management.
- Asynchronous rider dispatch.
- Rider location updates and nearby rider discovery.
- Safe rider offer acceptance and assignment.
- Real-time order tracking using Server-Sent Events (SSE).
- Payment webhook signature verification.
- AI-powered customer support.
- PostgreSQL persistence and Redis integration.

---

## 2. High-Level Architecture

```mermaid
flowchart TD
    Client[Client Applications]
    API[Spring Boot REST API]

    Auth[Authentication Module]
    Order[Order Management Module]
    Dispatch[Dispatch Module]
    Rider[Rider Management Module]
    Payment[Payment Module]
    Tracking[Live Tracking Module]
    Support[AI Support Module]

    DB[(PostgreSQL)]
    Redis[(Redis)]
    Worker[Async Dispatch Worker]

    Client --> API

    API --> Auth
    API --> Order
    API --> Rider
    API --> Payment
    API --> Tracking
    API --> Support

    Order --> DB
    Order --> Worker
    Worker --> DB
    Worker --> Dispatch

    Dispatch --> Redis
    Dispatch --> DB

    Rider --> Redis
    Rider --> DB

    Tracking --> Redis
    Tracking --> DB

    Payment --> DB
    Support --> DB
```

---

## 3. Technology Stack

| Component | Technology | Responsibility |
|---|---|---|
| Backend | Java, Spring Boot | REST APIs and business logic |
| Security | Spring Security, JWT | Authentication and authorization |
| Database | PostgreSQL | Persistent application data |
| Cache and location | Redis | Fast rider location operations |
| API communication | REST | Client-server communication |
| Live tracking | Server-Sent Events (SSE) | Real-time order updates |
| Build tool | Maven | Dependency and build management |
| Containerization | Docker | Application packaging |
| Cloud deployment | Azure Container Apps | Backend hosting |

---

## 4. Application Modules

### 4.1 Authentication and Authorization

The authentication module manages user registration, login, and access control.

Supported roles:

- CUSTOMER
- RESTAURANT
- RIDER
- ADMIN

Authentication flow:

1. A user registers or logs in.
2. The backend validates the supplied credentials.
3. The application generates a JWT access token.
4. The client sends the token in the Authorization header.
5. Spring Security validates the token and checks the user's role.

Protected endpoints enforce role-based access.

### 4.2 Order Management

The order module manages the order lifecycle.

Main responsibilities:

- Creating customer orders.
- Validating incoming requests.
- Preventing duplicate order creation using an Idempotency-Key.
- Persisting order information.
- Managing valid order status transitions.

Order lifecycle:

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

Only permitted transitions are accepted by the backend.

### 4.3 Asynchronous Dispatch

Rider assignment is handled asynchronously instead of executing the complete dispatch process inside the order creation HTTP request.

Dispatch workflow:

1. An order is created and persisted.
2. A dispatch task is made available for background processing.
3. The dispatch worker processes pending tasks.
4. The system searches for eligible nearby riders.
5. An offer is created for a suitable rider.
6. The rider can accept the offer within the configured offer window.
7. If the offer expires or is rejected, dispatch can try another eligible rider.

This separation keeps order creation responsive while dispatch processing continues independently.

### 4.4 Rider Management and Location

The rider module manages rider availability, capacity, and location updates.

Riders periodically send their latest latitude and longitude to the backend.

Redis is used for fast geospatial rider lookup.

The dispatch module uses location and availability information to identify suitable riders.

Riders are considered offline when their location updates become stale according to the configured timeout.

### 4.5 Safe Rider Assignment

The system must prevent multiple riders from being assigned to the same order and prevent riders from exceeding their configured capacity.

Assignment operations use database consistency and concurrency protection to ensure that competing requests cannot create conflicting assignments.

### 4.6 Real-Time Tracking

The tracking module allows customers to receive order status and rider location updates.

The customer connects to the order tracking endpoint using Server-Sent Events.

```mermaid
sequenceDiagram
    participant C as Customer
    participant API as Spring Boot API
    participant DB as PostgreSQL
    participant R as Redis
    participant Rider as Rider

    C->>API: Connect to order tracking
    API->>DB: Validate order access
    DB-->>API: Order details
    API-->>C: SSE connection established

    Rider->>API: Send location update
    API->>R: Update rider location
    API->>DB: Persist required data
    API-->>C: Tracking update
```

This allows customers to follow delivery progress without repeatedly polling the order endpoint.

### 4.7 Payment Webhook

The payment module processes payment provider webhook events.

Security measures include:

- HMAC-SHA256 signature verification.
- Timestamp validation.
- Rejection of invalid signatures.
- Duplicate event protection.
- Payment and order state consistency.

The backend processes a payment event only after validating its authenticity.

### 4.8 AI Customer Support

The support module provides answers to customer questions using actual order information.

It supports questions related to:

- Current order status.
- Delivery delays.
- Delivery progress.
- Possible delay reasons.

The module uses application order data as context rather than relying only on generic responses.

---

## 5. Database and Redis Responsibilities

### PostgreSQL

PostgreSQL is the persistent data store for application records, including:

- User and authentication information.
- Orders and order status.
- Rider and restaurant information.
- Rider assignments and offers.
- Payment events.
- Other application records.

### Redis

Redis supports performance-sensitive operations, including:

- Geospatial rider lookup.
- Frequently accessed location information.
- Fast availability-related operations where configured.

PostgreSQL remains the persistent source of application records.

---

## 6. Important API Endpoints

| Method | Endpoint | Purpose |
|---|---|---|
| POST | `/api/auth/register` | Register a user |
| POST | `/api/auth/login` | Authenticate a user |
| POST | `/api/orders` | Create an order |
| GET | `/api/orders/{id}` | Retrieve order details |
| POST | `/api/orders/{id}/status` | Update order status |
| POST | `/api/riders/{id}/location` | Update rider location |
| GET | `/api/riders/{id}/offers` | Retrieve rider offers |
| POST | `/api/riders/{id}/offers/{offerId}/accept` | Accept a rider offer |
| GET | `/api/orders/{id}/track` | Subscribe to live tracking |
| POST | `/api/payments/webhook` | Process payment events |
| POST | `/api/eval/actors` | Generate evaluation actors |
| POST | `/api/support/ask` | Ask AI customer support |

---

## 7. Deployment Architecture

The application is packaged as a Docker image and deployed to Azure Container Apps.

```mermaid
flowchart TD
    Dev[Developer]
    Git[GitHub Repository]
    Docker[Docker Image]
    ACR[Azure Container Registry]
    ACA[Azure Container Apps]
    PG[(Neon PostgreSQL)]
    Redis[(Redis Service)]

    Dev --> Git
    Git --> Docker
    Docker --> ACR
    ACR --> ACA
    ACA --> PG
    ACA --> Redis
    Client[Client Applications] --> ACA
```

### Deployment components

- **Source control:** GitHub
- **Container image registry:** Azure Container Registry
- **Application hosting:** Azure Container Apps
- **Database:** Neon PostgreSQL
- **Cache and geospatial operations:** Redis

Sensitive configuration values are supplied through deployment environment variables and secrets rather than hardcoded in the source code.

### Production health check

```http
GET /actuator/health
```

---

## 8. Reliability and Scalability Considerations

The architecture addresses important backend reliability concerns:

1. **Idempotency:** Prevents duplicate order creation when clients retry requests.
2. **Asynchronous processing:** Keeps rider dispatch outside the order creation request.
3. **Concurrency safety:** Protects rider assignment and capacity constraints.
4. **Redis geospatial lookup:** Supports efficient nearby rider discovery.
5. **JWT security:** Restricts access based on authenticated identity and role.
6. **Webhook verification:** Rejects unauthenticated payment events.
7. **Real-time updates:** SSE provides continuous delivery tracking.
8. **Persistent storage:** PostgreSQL stores important application records.

---

## 9. Local Development

### Prerequisites

- Java 21 or the Java version configured by the project.
- Maven.
- PostgreSQL.
- Redis.
- Docker (optional for local container execution).

### Run the application

```bash
git clone https://github.com/adityahogade/tomato-live.git

cd tomato-live

mvn clean install

mvn spring-boot:run
```

Configure the required database, Redis, and authentication environment variables before starting the application.

### Run tests

```bash
mvn test
```

---

## 10. Repository

**GitHub:** https://github.com/adityahogade/tomato-live

**Live API:** https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io

**Health Check:** https://tomato-live-api.bravemeadow-8bd3ba29.centralindia.azurecontainerapps.io/actuator/health

---

## Conclusion

Tomato Live demonstrates a modular backend architecture for a high-volume food delivery platform. It combines secure authentication, reliable order processing, asynchronous rider dispatch, geospatial location management, real-time tracking, payment verification, and AI-powered customer support in a single deployable Spring Boot application.
