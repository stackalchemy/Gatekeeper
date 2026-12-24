# GateKeeper Phase C Management API

Base path: `/api/v1`. Management endpoints require an RS256 bearer token unless marked public. Request and response bodies use JSON.

## Authentication and key management

### Endpoints

| Method | Path | Access | Purpose |
|---|---|---|---|
| POST | `/auth/login` | Public | Authenticate a platform or tenant administrator using username and password |
| POST | `/auth/gateway-token` | Public | Gateway client-credentials-style exchange using `clientId` and a high-entropy `clientSecret` |
| GET | `/auth/jwks.json` | Public | Publish public RSA JWKs only; cache lifetime is 60 seconds |

The client secret/password is checked against its BCrypt hash. Gateway identities are rejected by `/auth/login`; human identities are rejected by `/auth/gateway-token`. No public account creation endpoint exists.

Token responses contain `accessToken`, `tokenType` (`Bearer`) and `expiresIn` seconds. Tokens currently have a 15 minute lifetime unless configured otherwise.

### Claims and verification contract

Tokens use `alg=RS256`, `typ=JWT`, and a `kid` header. Claims are:

| Claim | Meaning |
|---|---|
| `iss` | Configured GateKeeper issuer |
| `aud` | `gatekeeper-management-api` for human management tokens, `gatekeeper-smart-gateway` for gateway tokens |
| `sub` | Management username or gateway client ID |
| `iat`, `exp` | Issued-at and expiration instants |
| `jti` | Unique token identifier |
| `user_id` | Management user database ID |
| `role` | Exactly `PLATFORM_ADMIN`, `TENANT_ADMIN`, or `GATEWAY_SERVICE` |
| `organization_id` | Present only for a tenant administrator |

Smart Gateway verification contract: fetch/cache `/api/v1/auth/jwks.json`; select a public key by JWT header `kid`; accept only RS256; validate signature, configured `iss`, **gateway audience only**, `exp` and `iat`; require role `GATEWAY_SERVICE` for configuration reads. Never accept a management audience for gateway service authentication. Treat `organization_id` as absent for gateway identities. The Gateway must verify locally and must not call the management service for each request.

### External key configuration and rotation

Required deployment properties map to environment variables:

| Environment variable | Purpose |
|---|---|
| `GATEKEEPER_JWT_ACTIVE_KEY_ID` | Active signing key identifier; must match a public-key filename stem |
| `GATEKEEPER_JWT_PRIVATE_KEY_PATH` | Path to the active unencrypted PKCS#8 PEM private key (`BEGIN PRIVATE KEY`) |
| `GATEKEEPER_JWT_PUBLIC_KEY_DIRECTORY` | Directory of X.509 PEM public keys (`BEGIN PUBLIC KEY`), each named `<kid>.pem` |
| `GATEKEEPER_JWT_ISSUER` | Issuer string; default `gatekeeper-api-management` |
| `GATEKEEPER_JWT_MANAGEMENT_AUDIENCE` | Management audience; default `gatekeeper-management-api` |
| `GATEKEEPER_JWT_GATEWAY_AUDIENCE` | Gateway audience; default `gatekeeper-smart-gateway` |
| `GATEKEEPER_JWT_ACCESS_TOKEN_TTL` | ISO-8601 duration; default `PT15M` |

Database configuration uses `DB_URL` (defaults to the local GateKeeper MySQL URL), `DB_USERNAME` (defaults to `root` for local development), and required `DB_PASSWORD`. Supply the database password through the deployment secret manager or protected process environment. Do not commit it to properties files or command history.

The service refuses to start if the active key pair is missing, invalid, below 2048 bits, or mismatched. Private key files must be mounted from a secret manager or protected filesystem, readable only by the service identity. Never put private keys in application properties, source control, container images, logs, or API responses. Do not pass private-key contents on command lines.

Serve login and gateway token exchanges only over TLS. Do not log authorization headers, request credential fields, access tokens, or key material.

Rotation: place the next public key as `<new-kid>.pem` in the public-key directory, configure the matching new private-key path and active key ID, then restart/roll out the service. Keep prior public keys in the directory so existing tokens still verify. Remove a retired public key only after the maximum token lifetime plus deployment/cache propagation allowance. The JWKS endpoint never exposes private RSA parameters.

## Authorization

| Operation | PLATFORM_ADMIN | TENANT_ADMIN | GATEWAY_SERVICE |
|---|---|---|---|
| Create/list organizations; activate, suspend, soft-delete | Yes | No | No |
| Read organization | Any | Own organization only | No |
| Provision tenant admin, platform admin, gateway service; enable/disable management users | Yes | No | No |
| Create/read/update/activate/deactivate/delete routes and read versions | Any organization | Own organization only | No |
| Read active routes | Yes | Own organization | Yes, any requested organization only while both it and the route are active |

All authenticated requests resolve the current enabled user from the token subject and verify that `user_id`, role, and organization claims still match the database. Disabling a user therefore blocks subsequent calls even while its token remains unexpired. Service-level organization checks remain in force in addition to controller role checks.

## Organization endpoints

| Method | Path | Access | Success |
|---|---|---|---|
| POST | `/organizations` | Platform admin | 201; creates a pending organization |
| GET | `/organizations` | Platform admin | 200; organization list |
| GET | `/organizations/{organizationId}` | Platform admin or owning tenant admin | 200 |
| POST | `/organizations/{organizationId}/activate` | Platform admin | 200 |
| POST | `/organizations/{organizationId}/suspend` | Platform admin | 200 |
| DELETE | `/organizations/{organizationId}` | Platform admin | 200; soft deletion |

Create body: `{"name":"Acme","slug":"acme"}`. Slugs must be lowercase letters/numbers separated by single hyphens.

## Management user endpoints

| Method | Path | Access | Success |
|---|---|---|---|
| POST | `/management-users/organizations/{organizationId}/tenant-admins` | Platform admin | 201 |
| POST | `/management-users/platform-admins` | Platform admin | 201 |
| POST | `/management-users/gateway-services` | Platform admin | 201 |
| GET | `/management-users/{userId}` | Platform admin | 200 |
| PATCH | `/management-users/{userId}/enabled` | Platform admin | 204 |

Human provisioning bodies contain `username` and `password` (12–72 UTF-8 bytes); gateway provisioning contains `clientId` and `clientSecret` (32–72 UTF-8 bytes). The 72-byte limit avoids BCrypt's input truncation behavior. Passwords/secrets are BCrypt-encoded before persistence. Responses never include hashes or submitted secrets.

Each organization may have at most one `TENANT_ADMIN`. Provisioning a second tenant administrator for an organization is rejected. Multiple platform administrators and gateway service identities are allowed because their `organization_id` is `NULL`; usernames remain globally unique.

The first platform administrator must be initialized out of band using [the provisioning procedure](initial-platform-admin-provisioning.md). No automatic bootstrap and no public self-registration are implemented.

## Route endpoints

All paths below are scoped by organization. Platform administrators can manage any organization; a tenant administrator can manage only its own. Route creation body includes `routeId`, `name`, `pathPattern`, `targetBaseUrl`, optional `targetPathPrefix`, positive rate/timeout, `idempotencyEnabled`, a nonempty `allowedMethods` list, and optional ordered `headerRules`.

| Method | Path | Success |
|---|---|---|
| POST | `/organizations/{organizationId}/routes` | 201; route and configuration version 1 |
| GET | `/organizations/{organizationId}/routes` | 200; all live routes including inactive |
| GET | `/organizations/{organizationId}/routes/{routeId}` | 200 |
| PUT | `/organizations/{organizationId}/routes/{routeId}` | 200; new configuration version |
| POST | `/organizations/{organizationId}/routes/{routeId}/activate` | 200; new configuration version |
| POST | `/organizations/{organizationId}/routes/{routeId}/deactivate` | 200; new configuration version |
| DELETE | `/organizations/{organizationId}/routes/{routeId}` | 204; final version retained |
| GET | `/organizations/{organizationId}/routes/{routeId}/versions` | 200; human administrators only |

Header rules require an uppercase `ADD` or `REMOVE`; `ADD` requires a nonblank value and `REMOVE` requires no value. Credential-bearing headers (`Authorization`, `Proxy-Authorization`, `Cookie`, `Set-Cookie`, `X-API-Key`, and `X-Auth-Token`) are rejected because Phase C has no secret-reference mechanism. Do not place credentials or tokens in other header values.

## Gateway configuration endpoints

| Method | Path | Access | Success |
|---|---|---|---|
| GET | `/gateway/configurations/{organizationId}/routes` | Gateway service only | 200; active routes for an active organization |
| GET | `/gateway/configurations/{organizationId}/routes/{routeId}` | Gateway service only | 200; active route in an active organization |

Gateway identities cannot mutate routes, read configuration history, or access organization/user management APIs.

## Error responses

Errors use `{ "timestamp", "status", "error", "message", "path", "validationErrors" }`. Invalid requests return 400, missing records 404, duplicate or invalid state conflicts 409, unauthenticated requests 401, and authenticated but forbidden requests 403. Authentication errors use generic messages and do not identify whether a username/client ID exists.
