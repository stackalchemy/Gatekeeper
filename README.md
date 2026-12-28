# GateKeeper — API Management & Smart API Gateway

**GateKeeper** is a Spring Boot-based API Management and Smart Gateway platform designed to manage API consumers, organizations, routes, authentication, backend forwarding and API traffic.

The project follows a **Control Plane + Data Plane + Analytics** architecture using Java, Spring Boot and microservices.

## Project Overview

GateKeeper consists of three independent services:

| Service | Responsibility | Port | Current status |
|---|---|---:|---|
| API Management Service | Organizations, users, API consumers, routes and authentication | 8082 | Core implementation completed |
| Smart Gateway Service | Authentication, route matching, authorization and backend forwarding | 8080 | Core implementation completed |
| Analytics Service | API traffic analytics and reporting | 8081 | Initial foundation completed; development ongoing |

## Architecture

```text
                  API Consumers
                        |
                        | Access Token
                        v
              +----------------------+
              |   Smart API Gateway  |
              |       :8080          |
              +----------------------+
                        |
              Authentication & Authorization
                        |
                 Route Matching
                        |
                 Backend Forwarding
                        |
                        v
                Backend Services


       +--------------------------------+
       |     API Management Service     |
       |             :8082              |
       +--------------------------------+
          |             |            |
          |             |            |
      Organizations   API Routes   API Consumers
          |             |            |
          +-------------+------------+
                        |
                    MySQL DB

       +--------------------------------+
       |        Analytics Service       |
       |             :8081              |
       +--------------------------------+
                        |
                  Kafka / MongoDB
                 (Planned integration)
```

## Technology Stack

| Category | Technologies |
|---|---|
| Language | Java 21 |
| Backend Framework | Spring Boot 4.2.0 |
| API Security | Spring Security, OAuth2 Resource Server |
| Authentication | JWT, RS256, JWKS |
| Database | MySQL |
| ORM | Spring Data JPA, Hibernate |
| Database Migrations | Flyway |
| Gateway HTTP Client | Apache HttpClient 5 |
| Caching / Rate Limiting | Redis (planned implementation) |
| Event Processing | Apache Kafka (planned analytics integration) |
| Analytics Database | MongoDB (planned analytics integration) |
| Build Tool | Maven |

---

# 1. Implemented Features

## A. API Management Service — Control Plane

The API Management Service is responsible for managing organizations, management users, API consumers and route configurations.

### Organization and User Management
- Organization management.
- Management user provisioning.
- Role-based access control.
- Platform administrator and tenant administrator roles.
- Organization-level tenant isolation.
- Database-level tenant administrator uniqueness constraint.

### API Route Management
- Create and manage API routes.
- Configure backend target URLs.
- Configure allowed HTTP methods.
- Configure route activation and deactivation.
- Configure request header policies.
- Configure response timeout.
- Route configuration versioning.
- Audit and route change handling.

### Authentication and Authorization
- RS256 JWT signing.
- Public JWKS endpoint.
- Separate audiences for management users, gateway services and API consumers.
- Gateway service authentication.
- API consumer credential provisioning.
- BCrypt password and client-secret hashing.
- Short-lived access tokens.
- Organization-scoped API consumer identity.

### Database
- MySQL integration.
- Spring Data JPA and Hibernate.
- Flyway database migrations.
- V1–V4 migration implementation.
- Hibernate schema validation.

## B. Smart Gateway Service — Data Plane

The Smart Gateway is responsible for receiving incoming API requests, authenticating clients, matching routes and forwarding requests to backend services.

### Route Configuration
- Fetches active routes from API Management.
- Authenticates with gateway service credentials.
- Loads route configurations during application startup.
- Periodically refreshes route configurations.
- Maintains immutable route snapshots.
- Preserves the previous valid configuration if refresh fails.

### Route Matching
- Exact path matching.
- HTTP method validation.
- 404 Not Found handling.
- 405 Method Not Allowed handling.
- Deterministic handling of duplicate exact-path routes.

### Security
- RS256 JWT validation.
- JWKS-based public-key verification.
- Issuer and audience validation.
- API consumer identity validation.
- Organization-level route authorization.
- Separate gateway and API consumer token contracts.
- Consumer status verification with bounded caching.
- Fail-closed behavior when consumer status cannot be verified after cache expiry.

### Reverse Proxy
- GET, POST, PUT, PATCH, DELETE, OPTIONS and HEAD support.
- Request forwarding to configured backend services.
- Response status and body forwarding.
- Header filtering.
- Configurable header policies.
- Per-route response timeout.
- Backend connection error handling.
- Timeout handling.

### Backend Destination Security
- Exact hostname and port allowlisting.
- DNS address validation.
- Pinned DNS resolution for outbound requests.
- HTTPS hostname verification.
- Redirects are not automatically followed.
- Rejection of unsafe destination URLs.
- Protection against path traversal in configured route targets.
- Blocking of prohibited local and private destinations by default.

### Error Handling
- 401 Unauthorized.
- 403 Forbidden.
- 404 Not Found.
- 405 Method Not Allowed.
- 502 Bad Gateway.
- 503 Service Unavailable for unavailable consumer-status verification.
- 504 Gateway Timeout.
- Sanitized internal error responses.

---

# 2. Work Currently in Progress

The following work is planned or being completed by the other project contributor.

## Phase E — Rate Limiting and Idempotency

- Redis integration.
- Per-consumer and/or per-route rate limiting.
- Configurable request quotas.
- HTTP 429 Too Many Requests responses.
- Idempotency-key support.
- Duplicate request protection.
- Rate-limiting tests.

## Phase F — Analytics Service

The Analytics Service currently has its Spring Boot application foundation, security configuration and health endpoint.

Remaining development:

- Kafka event publishing from Smart Gateway.
- Kafka consumer implementation.
- API request event processing.
- MongoDB integration.
- Request count analytics.
- Success and failure statistics.
- API usage metrics.
- Response-time analytics.
- Analytics REST APIs.
- Dashboard integration.

## Phase G — System Integration and Testing

- Integrate all three services.
- Verify end-to-end authentication.
- Verify API consumer authorization.
- Verify route configuration and forwarding.
- Verify rate limiting.
- Verify Kafka event delivery.
- Verify analytics persistence.
- Test service failures and recovery.
- Complete end-to-end integration tests.

## Phase H — Finalization

- Architecture documentation.
- Sequence diagrams.
- API documentation.
- Deployment documentation.
- Environment configuration documentation.
- Final system demonstration.
- Performance and security review.

---

# 3. Local Deployment Guide

The current implementation can be run as three separate Spring Boot applications.

## Prerequisites

Install the following:

- JDK 21.
- Maven (or use the included Maven Wrapper).
- MySQL 8.x.
- Redis — required when the rate-limiting implementation is integrated.
- Apache Kafka — required for the analytics event pipeline.
- MongoDB — required for analytics persistence.

**Current deployment note:** MySQL is required by the implemented API Management Service. Redis, Kafka and MongoDB are infrastructure requirements for the corresponding planned features, not proof that those features are already operational.

## Step 1 — Clone the Repository

```bash
git clone https://github.com/stackalchemy/Gatekeeper.git
cd Gatekeeper
```

## Step 2 — Configure MySQL

Create the database:

```sql
CREATE DATABASE gatekeeper_management;
```

Configure these environment variables for the API Management Service:

```text
DB_USERNAME=your_mysql_username
DB_PASSWORD=your_mysql_password
```

Flyway is configured to manage the database migrations.

**Important:** If your database has an earlier failed Flyway migration, inspect its history and schema before starting the service. Do not blindly run Flyway repair or modify migration history.

## Step 3 — Configure RSA Keys

API Management uses an RSA key pair for JWT signing.

Configure:

```text
GATEKEEPER_JWT_ACTIVE_KEY_ID=your_active_key_id
GATEKEEPER_JWT_PRIVATE_KEY_PATH=path_to_private_key
GATEKEEPER_JWT_PUBLIC_KEY_DIRECTORY=path_to_public_key_directory
```

Keep private keys outside the repository. Never commit private keys, passwords, tokens or client secrets.

## Step 4 — Start API Management Service

Navigate to:

```text
API-management-Service/API-management-Service
```

Run:

```bash
mvnw.cmd spring-boot:run
```

The service runs on:

```text
http://localhost:8082
```

Important endpoints:

```text
GET  /api/v1/auth/jwks.json
```

The service manages organizations, management users, API consumers, route configurations and token issuance.

## Step 5 — Configure Smart Gateway

Configure the following environment variables:

```text
GATEKEEPER_MANAGEMENT_BASE_URL=http://localhost:8082

GATEKEEPER_GATEWAY_CLIENT_ID=your_gateway_client_id
GATEKEEPER_GATEWAY_CLIENT_SECRET=your_gateway_client_secret

GATEKEEPER_JWT_ISSUER=gatekeeper-api-management
GATEKEEPER_JWT_JWKS_URI=http://localhost:8082/api/v1/auth/jwks.json
GATEKEEPER_JWT_GATEWAY_AUDIENCE=gatekeeper-smart-gateway
GATEKEEPER_JWT_API_CONSUMER_AUDIENCE=gatekeeper-api-consumer

GATEKEEPER_ORGANIZATION_ID=your_organization_id

GATEKEEPER_BACKEND_ALLOWED_DESTINATIONS=127.0.0.1:9000
GATEKEEPER_BACKEND_ALLOW_LOCAL_ADDRESSES=true
```

Replace the example backend address with the actual backend host and port.

The local-address setting should only be enabled for local development with an explicit destination allowlist.

## Step 6 — Start Smart Gateway

Navigate to:

```text
Smart-gateway-service/Smart-gateway-service
```

Run:

```bash
mvnw.cmd spring-boot:run
```

The service runs on:

```text
http://localhost:8080
```

Health endpoint:

```http
GET http://localhost:8080/health
```

## Step 7 — Configure Analytics Service

Navigate to:

```text
analytics-service/analytics-service
```

Run:

```bash
mvnw.cmd spring-boot:run
```

The service runs on:

```text
http://localhost:8081
```

The current implementation provides the application foundation and health endpoint. Kafka and MongoDB integration must be completed before the full analytics pipeline can be used.

---

# 4. API Consumer Authentication Flow

The current security model separates management users, gateway services and external API consumers.

1. An administrator creates an organization.
2. An administrator provisions an API consumer under that organization.
3. API Management generates a client secret and stores its BCrypt hash.
4. The API consumer exchanges its credentials for an access token.
5. The consumer sends the token to Smart Gateway.
6. Smart Gateway validates the JWT signature, issuer, audience and claims.
7. Smart Gateway checks the consumer's organization and active status.
8. Smart Gateway matches the incoming route.
9. The request is forwarded to the configured backend.
10. The backend response is returned through Smart Gateway.

Token endpoint:

```http
POST /api/v1/auth/api-client-token
```

Consumer provisioning endpoint:

```http
POST /api/v1/organizations/{organizationId}/api-consumers
```

---

# 5. Project Structure

```text
Gatekeeper/
│
├── API-management-Service/
│   └── API-management-Service/
│       ├── src/main/java/
│       ├── src/main/resources/
│       │   └── db/migration/
│       ├── src/test/
│       └── pom.xml
│
├── Smart-gateway-service/
│   └── Smart-gateway-service/
│       ├── src/main/java/
│       ├── src/main/resources/
│       ├── src/test/
│       ├── docs/
│       └── pom.xml
│
├── analytics-service/
│   └── analytics-service/
│       ├── src/main/java/
│       ├── src/main/resources/
│       ├── src/test/
│       └── pom.xml
│
└── docs/
    ├── d5-security-closure.md
    └── security-and-local-setup.md
```

---

# 6. Development Ownership

This section separates the work completed so far from the remaining contribution.

### Completed by the project owner

- Initial project architecture and microservices structure.
- API Management Service foundation.
- Organization and management-user management.
- Role-based access control.
- Route configuration management.
- JWT authentication and authorization.
- API consumer provisioning and token issuance.
- Smart Gateway route configuration.
- Route matching and HTTP method enforcement.
- Reverse proxy and backend forwarding.
- Organization-based route authorization.
- Backend destination security.
- DNS pinning and consumer revocation implementation.
- Database migrations and security documentation.

### Remaining work — being handled by the project teammate

- Redis-based rate limiting.
- Idempotency implementation.
- Analytics event pipeline.
- Kafka producer and consumer integration.
- MongoDB persistence.
- Analytics APIs and metrics.
- Complete three-service integration.
- Final end-to-end verification.
- Final deployment and project documentation.

Ownership describes the division of project work; implementation and test completion should be verified against the final code and reports.

---

# 7. Testing

The project contains automated tests for the implemented service functionality.

Testing areas include:

- API Management service tests.
- JWT authentication and authorization.
- API consumer provisioning.
- Route matching.
- Route configuration refresh.
- Backend forwarding.
- Destination validation.
- Security and error handling.
- Integration testing with mock HTTP servers.

Final test counts and successful execution should be added after the complete test suites have been rerun.

---

# 8. Current Project Status

| Component | Status |
|---|---|
| API Management Service | Core implementation completed |
| Smart Gateway Service | Core implementation completed |
| API Consumer Authentication | Implemented |
| Backend Forwarding | Implemented |
| Destination Security | Implemented |
| Flyway Migrations | Implemented; live database verification pending |
| Redis Rate Limiting | Remaining |
| Idempotency | Remaining |
| Analytics Service | Foundation completed |
| Kafka Integration | Remaining |
| MongoDB Analytics | Remaining |
| Full System Integration | Remaining |
| Final Deployment Verification | Remaining |

## Project Goal

The goal of GateKeeper is to provide a centralized API management platform that enables organizations to manage API consumers, configure backend routes, authenticate API requests, enforce access policies, forward traffic securely and analyze API usage.

The completed Control Plane and Data Plane establish the core foundation. The remaining work focuses on traffic management, analytics, complete service integration and final deployment readiness.

**Repository:** https://github.com/stackalchemy/Gatekeeper

**Project Type:** Backend Engineering / API Management / Microservices

**Primary Technologies:** Java, Spring Boot, Spring Security, MySQL, Redis, Kafka, MongoDB and JWT.
