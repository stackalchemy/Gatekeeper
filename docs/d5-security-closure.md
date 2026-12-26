# D5 security closure: backend egress, consumer revocation, and migration checks

## Backend destination DNS and TLS

The Smart Gateway validates the exact configured `host:port` and resolves the hostname once per outbound request. The complete address set must pass the destination policy; one prohibited answer rejects the target. The validated address snapshot is then supplied to Apache HttpClient's per-request DNS resolver. That resolver has no fallback and returns only the captured addresses for the exact hostname. This closes the DNS check-to-connect lookup gap for this direct HTTP client path. Each request gets a fresh connection manager, so a pooled connection cannot outlive the validation snapshot.

The request URI retains the configured hostname. HTTPS therefore retains hostname-based SNI and certificate hostname verification, and the default JVM trust store continues to validate the certificate chain. Redirects are disabled in the HTTP client. A redirect response is returned without following it; a `Location` header is only retained when its target separately passes destination policy.

Operationally, the exact destination allowlist still matters. DNS pinning is not a substitute for network egress controls, and the gateway must not be given broad destination entries. For deployments that need centralized outbound policy, an egress proxy/firewall with destination and resolved-IP enforcement is a sound additional control.

## API-consumer token revocation

API-consumer tokens remain distinct from gateway service tokens. The gateway authenticates to the Management Service with its gateway client credentials and a `GATEWAY_SERVICE` token. It uses that token to call the gateway-only consumer-status endpoint. The consumer's RS256 access token is only used to identify the consumer and organization at the public gateway route.

For every otherwise-valid consumer token and organization-matched route, the Smart Gateway asks the Management Service whether that consumer is still enabled and belongs to an active organization. A configurable local cache defaults to 10 seconds (`GATEKEEPER_CONSUMER_STATUS_CACHE_TTL_MS`). Thus a disable operation may take up to that interval to affect a gateway that has cached `active=true`; after expiry, the gateway fails closed if Management Service status cannot be checked (503). Set the TTL to `0` for immediate checks with a Management Service request on every matched consumer request. Keep the Management Service reachable and the gateway client credential configured. API-consumer token expiry remains an independent upper bound, defaulting to five minutes.

This trades a bounded revocation delay for fewer control-plane requests. The cache is local to one gateway process and is not a distributed revocation store. Consumer tokens now use a separate five-minute default lifetime (`GATEKEEPER_JWT_API_CONSUMER_TTL`); management-user and gateway-service token lifetime remains controlled by `GATEKEEPER_JWT_ACCESS_TOKEN_TTL`.

## Flyway V1–V4 review

The configured migration location is `classpath:db/migration`; Flyway is enabled and Hibernate is in `validate` mode. Version order is V1 SQL, V2 SQL, V3 Java, then V4 SQL.

- V1 creates the control-plane schema and the unique `management_users.organization_id` index, which also supports the organization foreign key.
- Immediately before V2 only, `TenantAdminIndexPreparationCallback` verifies the expected FK and checks every non-NULL organization ID for duplicates. It inspects index definitions, prepares `ix_management_users_org_fk`, and ensures the expected unique index exists. V2 then drops the unique index. This temporarily allows multiple users per organization during the migration sequence.
- V3 checks duplicates and the FK again, restores the one-user-per-organization unique index, verifies both index definitions, then removes the temporary helper index and verifies the final state. Existing rows are not deleted or modified by V3.
- V4 creates `api_consumers` with a unique client ID, organization FK (`ON DELETE RESTRICT`), and organization/enabled index. It depends on `organizations` from V1 and is intended to run after V3.

MySQL DDL can implicitly commit. If V2 has a `success=0` Flyway history row, normal startup/migrate should not be treated as recovery. A failed history row may coexist with partial DDL. Do not run `repair` or alter indexes until the read-only checks below match the expected state and the approved recovery sequence is reviewed. In particular, V4 has no `IF NOT EXISTS`; if V4 DDL created the table but Flyway recorded failure, do not blindly retry it or repair history.

No live MySQL check was performed as part of this task. Earlier user-provided observations reported MySQL 8.0.46 with V1 successful, V2 failed on its `DROP INDEX` (error 1553), the original unique index present, the helper index absent, and no duplicate non-NULL organization IDs. Those are historical observations, not a claim about the database's current state.

### Read-only diagnostic SQL

Run only after confirming the selected connection is the intended database. These statements are read-only.

```sql
SELECT DATABASE() AS selected_database, VERSION() AS mysql_version;

SELECT installed_rank, version, description, script, checksum, success
FROM gatekeeper_management.flyway_schema_history
ORDER BY installed_rank;

SELECT index_name, non_unique, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS indexed_columns
FROM information_schema.statistics
WHERE table_schema = 'gatekeeper_management' AND table_name = 'management_users'
GROUP BY index_name, non_unique
ORDER BY index_name;

SELECT constraint_name, column_name, referenced_table_name, referenced_column_name
FROM information_schema.key_column_usage
WHERE table_schema = 'gatekeeper_management'
  AND table_name = 'management_users'
  AND constraint_name = 'fk_management_users_organization';

SELECT organization_id, COUNT(*) AS user_count
FROM gatekeeper_management.management_users
WHERE organization_id IS NOT NULL
GROUP BY organization_id
HAVING COUNT(*) > 1
ORDER BY organization_id;

SELECT table_name
FROM information_schema.tables
WHERE table_schema = 'gatekeeper_management' AND table_name = 'api_consumers';

SELECT index_name, non_unique, GROUP_CONCAT(column_name ORDER BY seq_in_index) AS indexed_columns
FROM information_schema.statistics
WHERE table_schema = 'gatekeeper_management' AND table_name = 'api_consumers'
GROUP BY index_name, non_unique
ORDER BY index_name;
```

### Safe recovery outline

1. Stop API Management Service and verify the selected schema/version, full Flyway history, user duplicates, FK, and all `management_users` indexes using the read-only queries above. Stop if any result differs from the reviewed expected state or if duplicates are returned.
2. Preserve a current database backup. Never delete or edit user rows to resolve duplicates.
3. If V2 is failed, do not start normal application migration. Review the exact current index/FK state and use the separately approved V2 recovery procedure: prepare the helper index through the application Flyway callback, run Flyway repair only after preconditions are verified, then run the application with a target that executes V2 and V3. Verify each migration and final index/FK state before allowing startup to continue to V4.
4. If V1–V3 are successful and V4 is pending, start the normal application migration path and verify V4 plus its table/FK/index definitions. If V4 is failed or its table exists despite failed history, stop for a dedicated recovery review; do not blindly repair or rerun.
5. Keep live migration commands separate from test-schema commands and verify the JDBC schema before each operation.

The callback, V3 and V4 behavior has been inspected from project files. The steps above are a recovery outline; they are not a substitute for confirming the current live schema before any repair or migration.
