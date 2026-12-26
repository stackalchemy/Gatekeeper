# GateKeeper Security and Local Setup

## Identity and trust boundaries

GateKeeper has separate credentials for the control plane and the data plane.

### Gateway to API Management

The Smart Gateway authenticates to API Management with a provisioned `GATEWAY_SERVICE` client ID and secret at `POST /api/v1/auth/gateway-token`. The Management Service stores the credential as a BCrypt hash and returns a short-lived RS256 JWT for the gateway audience (`gatekeeper-smart-gateway` by default). The Gateway uses this token only to fetch active route configuration. It does not use this credential as an external API caller identity.

### External API client to Smart Gateway

An enabled API consumer is provisioned under one organization by an authorized platform or tenant administrator. API Management generates a 256-bit random client secret, stores only its BCrypt hash, and returns the secret once from:

```http
POST /api/v1/organizations/{organizationId}/api-consumers
Authorization: Bearer <management-user-token>
Content-Type: application/json

{"clientId":"orders-client"}
```

The client exchanges its client ID and secret at `POST /api/v1/auth/api-client-token`. That endpoint returns a short-lived RS256 access token. It uses the same signing key and public JWKS as other API Management tokens, but has a distinct audience and token contract:

| Claim | Contract |
| --- | --- |
| `iss` | `gatekeeper-api-management` by default |
| `aud` | `gatekeeper-api-consumer` by default |
| JOSE `alg` | RS256 |
| JOSE `kid` | Active API Management signing key ID |
| `sub` | API consumer client ID |
| `role` | `API_CONSUMER` |
| `token_use` | `api_consumer` |
| `consumer_id` | Positive API consumer database ID |
| `organization_id` | Positive owning organization ID |
| `iat`, `exp`, `jti` | Issuance time, configured token expiry, unique token ID |

The Gateway validates signature, issuer, expiry, the dedicated API-consumer audience, token-use marker, role, and positive identity claims. The Management Service's separate management-user and gateway-service token audiences are not accepted as API consumer tokens. API consumer tokens are not accepted by Management Service APIs.

The API Management Service adds the `api_consumers` table through Flyway migration V4. Normal API Management startup applies the migration when it is pending. No live MySQL migration was run as part of this change.

### Route authorization

After exact path and method matching, the Gateway checks that the authenticated principal has the `API_CONSUMER` token contract and that `organization_id` equals the matched route's organization ID. A missing or invalid token receives 401. A valid but ineligible identity, including a `GATEWAY_SERVICE` token or a consumer from another organization, receives 403. Client-supplied identity headers are not used.

The initial policy is organization-scoped: a consumer can call active routes belonging to its organization. It does not yet provide per-route grants, scopes, quotas, or fine-grained permissions. Disabling the API consumer prevents new tokens; already-issued tokens remain valid until their short expiry.

Cross-origin browser CORS policy and rate limiting are not configured by this MVP. Add explicit origin and quota policies before exposing browser clients or public client-credential issuance broadly.

## Backend destination validation

Every backend request must match an explicitly configured exact host and port in `GATEKEEPER_BACKEND_ALLOWED_DESTINATIONS`. The Gateway resolves the host before forwarding and rejects the target if any returned address is prohibited. Loopback, private, link-local, carrier-grade NAT, unspecified, and multicast addresses are rejected by default. Cloud metadata addresses and known metadata DNS names remain blocked. Local destinations require both an exact host:port allowlist entry and `GATEKEEPER_BACKEND_ALLOW_LOCAL_ADDRESSES=true`.

The Gateway rejects backend URLs containing credentials, query strings, or fragments. Route path, target base path, and target prefix traversal segments (including percent-encoded dot segments) are rejected. Incoming request query parameters remain supported. Backend redirects are disabled, so a 3xx response is returned without following its `Location`; a redirect location that fails the destination policy is removed from the response.

Example local setting (replace the port with the backend's actual port):

```text
GATEKEEPER_BACKEND_ALLOWED_DESTINATIONS=127.0.0.1:9000
GATEKEEPER_BACKEND_ALLOW_LOCAL_ADDRESSES=true
```

The current JDK HTTP client does not expose a per-request pinned DNS resolver. Validation resolves all addresses immediately before the HTTP request and rejects mixed or prohibited answers, but the HTTP client may resolve the hostname again when it connects. Exact hostname allowlisting, pre-connect resolution checks, and disabled redirects reduce risk but do not eliminate DNS rebinding or check-to-connect races. For deployments where hostile DNS is in scope, use an HTTP client with a pinned custom DNS resolver or an egress proxy/firewall that enforces the same destination policy.

## Environment variables

### Smart Gateway

| Variable | Required | Default / format |
| --- | --- | --- |
| `GATEKEEPER_MANAGEMENT_BASE_URL` | No | `http://localhost:8082` |
| `GATEKEEPER_GATEWAY_CLIENT_ID` | Yes for route loading | Provisioned gateway service ID |
| `GATEKEEPER_GATEWAY_CLIENT_SECRET` | Yes for route loading | Provisioned gateway service secret; never log it |
| `GATEKEEPER_JWT_ISSUER` | No | `gatekeeper-api-management` |
| `GATEKEEPER_JWT_JWKS_URI` | No | `http://localhost:8082/api/v1/auth/jwks.json` |
| `GATEKEEPER_JWT_GATEWAY_AUDIENCE` | No | `gatekeeper-smart-gateway` |
| `GATEKEEPER_JWT_API_CONSUMER_AUDIENCE` | No | `gatekeeper-api-consumer` |
| `GATEKEEPER_ORGANIZATION_ID` | Yes for route loading | Positive numeric organization ID |
| `GATEKEEPER_ROUTE_REFRESH_INTERVAL_MS` | No | `30000` |
| `GATEKEEPER_BACKEND_ALLOWED_DESTINATIONS` | Yes for forwarding | Comma-separated exact `host:port` entries; no wildcard syntax |
| `GATEKEEPER_BACKEND_ALLOW_LOCAL_ADDRESSES` | No | `false`; set `true` only for local development with explicit host:port entries |

### API Management

API Management still uses `DB_USERNAME`, `DB_PASSWORD`, `GATEKEEPER_JWT_ACTIVE_KEY_ID`, `GATEKEEPER_JWT_PRIVATE_KEY_PATH`, and `GATEKEEPER_JWT_PUBLIC_KEY_DIRECTORY`. Optional token settings are `GATEKEEPER_JWT_ISSUER`, `GATEKEEPER_JWT_MANAGEMENT_AUDIENCE`, `GATEKEEPER_JWT_GATEWAY_AUDIENCE`, `GATEKEEPER_JWT_API_CONSUMER_AUDIENCE`, and `GATEKEEPER_JWT_ACCESS_TOKEN_TTL`. Defaults for audiences and token TTL are documented in `application.properties`.

## Local demonstration

1. Start API Management on port 8082 with its MySQL and RSA key environment configured. Ensure the public key is available at `/api/v1/auth/jwks.json`.
2. Provision a `GATEWAY_SERVICE` credential through the existing platform-admin management flow. Configure its client ID and secret in the Smart Gateway environment.
3. Provision an active organization route through the existing route management API. Set its backend target to a local HTTP server, and set an exact matching host and port in the Gateway destination allowlist. For a local backend, enable local addresses explicitly.
4. Configure `GATEKEEPER_ORGANIZATION_ID` to the route's organization ID, then start Smart Gateway on port 8080.
5. Verify `GET http://localhost:8080/health` returns UP. This endpoint remains public.
6. Provision an API consumer for the route's organization using a management-user token. Store the returned client secret in the caller's local secret store; it is returned only during provisioning.
7. Exchange the consumer credentials at `POST http://localhost:8082/api/v1/auth/api-client-token` with JSON `{"clientId":"<client-id>","clientSecret":"<client-secret>"}`. Send the returned access token as `Authorization: Bearer <access-token>` to a configured Gateway path.
8. Confirm the configured backend receives the request and its response is returned. A consumer from another organization, a gateway service token, or an invalid token must not reach the backend.

Do not put real credentials, access tokens, private keys, or consumer secrets in source control or test fixtures.
