# Tenant-admin uniqueness recovery

The required final schema permits at most one non-NULL `management_users.organization_id`. V1 creates the named unique index `uk_management_users_organization`, which also supports `fk_management_users_organization`. V2 is retained unchanged because it may already be present in migration history. Its `DROP INDEX` step needs a temporary supporting index on MySQL.

`TenantAdminIndexPreparationCallback` runs only for Flyway's `BEFORE_EACH_MIGRATE` event when the pending migration version is exactly 2. Before V2, it checks all non-NULL organization IDs for duplicates, verifies the organization foreign key, and uses `information_schema.statistics` to prepare `ix_management_users_org_fk` and ensure the V1 unique index exists. It does not inspect only tenant-admin roles because uniqueness applies to every non-NULL value in the column.

V3 is a Java Flyway migration so it can inspect the actual index state and be retried after MySQL DDL commits. It first checks all non-NULL organization IDs. If duplicates exist, it fails before changing indexes and leaves every user row untouched. If the named unique index is missing, it adds it. It then re-reads `information_schema` and drops the temporary helper index only after confirming the unique index is present. On retry, it observes whichever index operations already completed and continues toward the same final schema.

For a current database with V1 successful and V2 failed, the approved operational sequence is: confirm the duplicate query is empty and inspect `SHOW CREATE TABLE`; stop application writers; run Flyway repair to clear the failed V2 history entry; run Flyway migrate with this callback and V3; then verify V1/V2/V3 success, the named unique index, the foreign key, and index state. These commands must only be run after separate approval. Do not repair migration history or run migrations against a live database as part of ordinary tests.

For a fresh database, Flyway applies V1, the callback prepares V2, V2 runs, and V3 restores the unique index. For a database where V2 already succeeded, the callback does not run for V2; V3 checks for duplicates and adds the unique index. Any duplicate organization IDs stop V3 for operator review; no automatic record changes are performed.

## Disposable MySQL integration tests

The opt-in integration suite connects only to the pre-existing schema `gatekeeper_migration_test`, using the JDBC URL supplied through `GATEKEEPER_MYSQL_IT_SERVER_URL` as its server base. It rejects a URL with a database path and any value containing `gatekeeper_management`. The test code verifies `DATABASE()` before each JDBC connection and constructs Flyway URLs only for the exact test schema. It never uses the application datasource configuration. Before and after each scenario, it disables foreign-key checks for that session, drops every base table in this schema (including `flyway_schema_history`), then restores foreign-key checks. **This schema is destructive test space:** reserve it exclusively for these tests and do not put user data in it. The test does not execute `CREATE DATABASE` or `DROP DATABASE`.

Environment variables:

| Variable | Required format | Example |
| --- | --- | --- |
| `GATEKEEPER_MYSQL_IT_SERVER_URL` | `jdbc:mysql://host[:port]` with an optional trailing slash and optional JDBC query string; no database path | `jdbc:mysql://127.0.0.1:3306` |
| `GATEKEEPER_MYSQL_IT_USERNAME` | MySQL account with schema-scoped privileges on the existing `gatekeeper_migration_test` schema to create, alter, index, drop, select, insert, and delete tables/rows, and read `information_schema` | `gatekeeper_test_runner` |
| `GATEKEEPER_MYSQL_IT_PASSWORD` | Password for that account; may be empty only if the MySQL account is configured for an empty password | `<your local test account password>` |

Use a MySQL 8.0.46 server and create `gatekeeper_migration_test` separately before running tests. Do not put `gatekeeper_management` in the URL or select a database in the URL. The suite constructs its JDBC URL by appending `/gatekeeper_migration_test` to the server URL. No global `CREATE` or `DROP` database privileges are needed. Use a dedicated local test account rather than application credentials.

From PowerShell in this module directory, set the values for the current shell and run the migration tests:

```powershell
$env:GATEKEEPER_MYSQL_IT_SERVER_URL = 'jdbc:mysql://127.0.0.1:3306'
$env:GATEKEEPER_MYSQL_IT_USERNAME = 'gatekeeper_test_runner'
$env:GATEKEEPER_MYSQL_IT_PASSWORD = '<set your local test-account password>'

.\mvnw.cmd -o '-Dtest=Gatekeeper.API_management_Service.Migration.MySqlTenantAdminMigrationRecoveryTest' test
```

Then run the complete automated suite with the same environment:

```powershell
.\mvnw.cmd -o test
```

The MySQL test class covers fresh V1/V2/V3 migration; the failed-V2 history repair path on the disposable schema; duplicate IDs across any management-user roles stopping V3 without row or index changes; FK and final index/history checks; and an injected failure after V3's unique-index DDL commits but before helper-index removal, followed by a Flyway retry. It checks that the inserted management-user row survives that partial-DDL retry.

Confirm the MySQL tests actually ran (and were not skipped) by inspecting the class report:

```powershell
[xml]$report = Get-Content 'target/surefire-reports/TEST-Gatekeeper.API_management_Service.Migration.MySqlTenantAdminMigrationRecoveryTest.xml'
$report.testsuite | Select-Object name, tests, failures, errors, skipped
```

Expected: `tests=4`, `failures=0`, `errors=0`, `skipped=0`. Maven must also finish with `BUILD SUCCESS`. If the variables are absent, the class is intentionally skipped; skipped tests do not verify MySQL behavior. The test class uses the compiled application Flyway library, `classpath:db/migration`, and explicitly registers `TenantAdminIndexPreparationCallback`, so the V3 Java migration and V2 callback are loaded by the actual integration test run.
