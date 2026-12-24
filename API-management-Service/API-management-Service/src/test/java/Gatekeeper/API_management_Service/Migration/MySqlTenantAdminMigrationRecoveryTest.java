package Gatekeeper.API_management_Service.Migration;

import Gatekeeper.API_management_Service.Configuration.TenantAdminIndexPreparationCallback;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Assumptions;
import org.flywaydb.core.api.migration.Context;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Opt-in real-MySQL tests isolated to the explicitly disposable gatekeeper_migration_test schema. */
class MySqlTenantAdminMigrationRecoveryTest {
    private static final String TEST_DATABASE = "gatekeeper_migration_test";
    private final String serverUrl = System.getenv("GATEKEEPER_MYSQL_IT_SERVER_URL");
    private final String username = System.getenv("GATEKEEPER_MYSQL_IT_USERNAME");
    private final String password = System.getenv("GATEKEEPER_MYSQL_IT_PASSWORD");

    @Test
    void freshDatabaseRunsV1V2CallbackAndV3ToFinalSchema() throws Exception {
        requireIntegrationConfiguration();
        withDatabase(database -> {
            Flyway throughV2 = flyway(database, true, MigrationVersion.fromVersion("2"));
            throughV2.migrate();
            assertThat(indexExists(database, "uk_management_users_organization", true)).isFalse();
            assertThat(indexExists(database, "ix_management_users_org_fk", false)).isTrue();
            assertThat(indexColumns(database, "ix_management_users_org_fk")).containsExactly("organization_id");
            assertThat(foreignKeyExists(database)).isTrue();
            assertThat(historySuccess(database, "2")).isTrue();

            flyway(database, true, null).migrate();
            assertFinalSchema(database);
            assertThat(historySuccess(database, "1")).isTrue();
            assertThat(historySuccess(database, "2")).isTrue();
            assertThat(historySuccess(database, "3")).isTrue();
        });
    }

    @Test
    void disposableV1SuccessV2FailureStateRepairsAndMigratesSafely() throws Exception {
        requireIntegrationConfiguration();
        withDatabase(database -> {
            Flyway withoutCallback = flyway(database, false, MigrationVersion.fromVersion("2"));
            assertThatThrownBy(withoutCallback::migrate).isInstanceOf(RuntimeException.class);
            assertThat(historySuccess(database, "1")).isTrue();
            assertThat(historyExists(database, "2")).isTrue();
            assertThat(historySuccess(database, "2")).isFalse();
            assertThat(indexExists(database, "uk_management_users_organization", true)).isTrue();
            assertThat(foreignKeyExists(database)).isTrue();

            // This repair is intentionally confined to the fixed disposable integration-test schema.
            withoutCallback.repair();
            Flyway recoveredThroughV2 = flyway(database, true, MigrationVersion.fromVersion("2"));
            recoveredThroughV2.migrate();
            assertThat(historySuccess(database, "2")).isTrue();
            assertThat(indexExists(database, "uk_management_users_organization", true)).isFalse();
            assertThat(indexExists(database, "ix_management_users_org_fk", false)).isTrue();
            assertThat(indexColumns(database, "ix_management_users_org_fk")).containsExactly("organization_id");
            assertThat(foreignKeyExists(database)).isTrue();

            flyway(database, true, null).migrate();
            assertFinalSchema(database);
            assertThat(historySuccess(database, "3")).isTrue();
        });
    }

    @Test
    void v3StopsOnDuplicateOrganizationIdsRegardlessOfRoleAndPreservesRows() throws Exception {
        requireIntegrationConfiguration();
        withDatabase(database -> {
            flyway(database, true, MigrationVersion.fromVersion("2")).migrate();
            try (Connection connection = openTestConnection(database);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO organizations(name,slug,status,created_at,updated_at) " +
                        "VALUES ('Duplicate guard org','duplicate-guard-org','ACTIVE',NOW(6),NOW(6))");
                statement.execute("INSERT INTO management_users(organization_id,role_id,username,password_hash,enabled,created_at,updated_at) " +
                        "SELECT o.id,r.id,'tenant-user','test-only-hash',TRUE,NOW(6),NOW(6) FROM organizations o " +
                        "JOIN management_roles r ON r.code='TENANT_ADMIN' WHERE o.slug='duplicate-guard-org'");
                statement.execute("INSERT INTO management_users(organization_id,role_id,username,password_hash,enabled,created_at,updated_at) " +
                        "SELECT o.id,r.id,'platform-with-org','test-only-hash',TRUE,NOW(6),NOW(6) FROM organizations o " +
                        "JOIN management_roles r ON r.code='PLATFORM_ADMIN' WHERE o.slug='duplicate-guard-org'");
            }
            Flyway throughV3 = flyway(database, true, null);
            assertThatThrownBy(throughV3::migrate)
                    .hasRootCauseInstanceOf(IllegalStateException.class)
                    .satisfies(failure -> {
                        Throwable cause = failure;
                        while (cause.getCause() != null) {
                            cause = cause.getCause();
                        }
                        assertThat(cause).hasMessageContaining("duplicate organization IDs");
                    });
            assertThat(userCountForOrganization(database, "duplicate-guard-org")).isEqualTo(2);
            assertThat(indexExists(database, "uk_management_users_organization", true)).isFalse();
            assertThat(indexExists(database, "ix_management_users_org_fk", false)).isTrue();
            assertThat(foreignKeyExists(database)).isTrue();
        });
    }

    @Test
    void v3RetryCompletesWhenUniqueIndexExistsButHelperIndexRemains() throws Exception {
        requireIntegrationConfiguration();
        withDatabase(database -> {
            flyway(database, true, MigrationVersion.fromVersion("2")).migrate();
            try (Connection connection = openTestConnection(database);
                 Statement statement = connection.createStatement()) {
                statement.execute("INSERT INTO organizations(name,slug,status,created_at,updated_at) " +
                        "VALUES ('Partial V3 org','partial-v3-org','ACTIVE',NOW(6),NOW(6))");
                statement.execute("INSERT INTO management_users(organization_id,role_id,username,password_hash,enabled,created_at,updated_at) " +
                        "SELECT o.id,r.id,'partial-v3-user','test-only-hash',TRUE,NOW(6),NOW(6) FROM organizations o " +
                        "JOIN management_roles r ON r.code='TENANT_ADMIN' WHERE o.slug='partial-v3-org'");
            }
            try (Connection connection = openTestConnection(database)) {
                Context interruptedContext = mock(Context.class);
                when(interruptedContext.getConnection()).thenReturn(failOnceOnHelperIndexDrop(connection));
                assertThatThrownBy(() -> new db.migration.V3__restore_one_tenant_admin_per_organization()
                        .migrate(interruptedContext)).isInstanceOf(SQLException.class)
                        .hasMessageContaining("simulated interruption after unique-index creation");
            }
            assertThat(indexExists(database, "uk_management_users_organization", true)).isTrue();
            assertThat(indexExists(database, "ix_management_users_org_fk", false)).isTrue();
            assertThat(foreignKeyExists(database)).isTrue();

            // The Flyway retry observes the committed unique index, removes the helper and records V3.
            flyway(database, true, null).migrate();
            assertFinalSchema(database);
            assertThat(userCountForOrganization(database, "partial-v3-org")).isEqualTo(1);
            assertThat(historySuccess(database, "1")).isTrue();
            assertThat(historySuccess(database, "2")).isTrue();
            assertThat(historySuccess(database, "3")).isTrue();
        });
    }

    private Connection failOnceOnHelperIndexDrop(Connection delegate) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(), new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    try {
                        Object result = method.invoke(delegate, args);
                        if (method.getName().equals("createStatement") && result instanceof Statement statement) {
                            return Proxy.newProxyInstance(Statement.class.getClassLoader(), new Class<?>[]{Statement.class},
                                    (statementProxy, statementMethod, statementArgs) -> {
                                        if (statementMethod.getName().equals("execute") && statementArgs != null
                                                && statementArgs.length > 0 && statementArgs[0] instanceof String sql
                                                && sql.contains("DROP INDEX ix_management_users_org_fk")) {
                                            throw new SQLException("simulated interruption after unique-index creation");
                                        }
                                        try {
                                            return statementMethod.invoke(statement, statementArgs);
                                        } catch (InvocationTargetException exception) {
                                            throw exception.getCause();
                                        }
                                    });
                        }
                        return result;
                    } catch (InvocationTargetException exception) {
                        throw exception.getCause();
                    }
                });
    }

    private void requireIntegrationConfiguration() {
        Assumptions.assumeTrue(serverUrl != null && !serverUrl.isBlank(), "Set GATEKEEPER_MYSQL_IT_SERVER_URL for disposable MySQL integration tests");
        Assumptions.assumeTrue(username != null && !username.isBlank(), "Set GATEKEEPER_MYSQL_IT_USERNAME for disposable MySQL integration tests");
        Assumptions.assumeTrue(password != null, "Set GATEKEEPER_MYSQL_IT_PASSWORD for disposable MySQL integration tests");
        assertThat(serverUrl.toLowerCase(java.util.Locale.ROOT)).doesNotContain("gatekeeper_management");
        assertThat(serverUrl).matches("jdbc:mysql://[^/?#]+/?(?:\\?.*)?");
        assertThat(serverUrl.toLowerCase(java.util.Locale.ROOT))
                .doesNotMatch(".*[?&](database|dbname|catalog)=.*");
    }

    private void withDatabase(SqlWork work) throws Exception {
        String database = TEST_DATABASE;
        try {
            resetTestSchema();
            work.run(database);
        } finally {
            resetTestSchema();
        }
    }

    private void resetTestSchema() throws SQLException {
        try (Connection connection = openTestConnection(TEST_DATABASE);
             Statement statement = connection.createStatement()) {
            List<String> tables = new ArrayList<>();
            try (ResultSet result = statement.executeQuery("SELECT table_name FROM information_schema.tables " +
                    "WHERE table_schema = DATABASE() AND table_type = 'BASE TABLE'")) {
                while (result.next()) {
                    tables.add(result.getString(1));
                }
            }

            statement.execute("SET FOREIGN_KEY_CHECKS = 0");
            try {
                for (String table : tables) {
                    statement.execute("DROP TABLE IF EXISTS `" + table.replace("`", "``") + "`");
                }
            } finally {
                statement.execute("SET FOREIGN_KEY_CHECKS = 1");
            }
        }
    }

    private Connection openTestConnection(String database) throws SQLException {
        if (!TEST_DATABASE.equals(database) || database.equalsIgnoreCase("gatekeeper_management")) {
            throw new IllegalArgumentException("MySQL integration tests may connect only to " + TEST_DATABASE);
        }
        Connection connection = DriverManager.getConnection(databaseUrl(database), username, password);
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT DATABASE()")) {
            if (!result.next() || !database.equals(result.getString(1))) {
                throw new SQLException("Connected schema does not match the dedicated MySQL test schema");
            }
            if (!connection.getMetaData().getDatabaseProductVersion().startsWith("8.0.46")) {
                throw new SQLException("MySQL integration tests require MySQL 8.0.46");
            }
            return connection;
        } catch (SQLException | RuntimeException exception) {
            try {
                connection.close();
            } catch (SQLException closeException) {
                exception.addSuppressed(closeException);
            }
            throw exception;
        }
    }

    private Flyway flyway(String database, boolean withCallback, MigrationVersion target) {
        String url = databaseUrl(database);
        if (!url.equals(databaseUrl(TEST_DATABASE))) {
            throw new IllegalArgumentException("Flyway may target only " + TEST_DATABASE);
        }
        var configuration = Flyway.configure().dataSource(url, username, password)
                .locations("classpath:db/migration");
        if (withCallback) configuration.callbacks(new TenantAdminIndexPreparationCallback());
        if (target != null) configuration.target(target);
        return configuration.load();
    }

    private void assertFinalSchema(String database) throws Exception {
        assertThat(indexExists(database, "uk_management_users_organization", true)).isTrue();
        assertThat(indexColumns(database, "uk_management_users_organization")).containsExactly("organization_id");
        assertThat(indexExists(database, "uk_management_users_username", true)).isTrue();
        assertThat(indexColumns(database, "uk_management_users_username")).containsExactly("username");
        assertThat(indexExists(database, "ix_management_users_role_enabled", false)).isTrue();
        assertThat(indexColumns(database, "ix_management_users_role_enabled")).containsExactly("role_id", "enabled");
        assertThat(indexExists(database, "ix_management_users_org_fk", false)).isFalse();
        assertThat(foreignKeyExists(database)).isTrue();
        assertThat(hasOrganizationDuplicates(database)).isFalse();
    }

    private boolean indexExists(String database, String index, boolean unique) throws Exception {
        try (Connection connection = openTestConnection(database);
             var statement = connection.prepareStatement("SELECT COUNT(*) FROM information_schema.statistics " +
                     "WHERE table_schema=DATABASE() AND table_name='management_users' AND index_name=? AND non_unique=?")) {
            statement.setString(1, index);
            statement.setInt(2, unique ? 0 : 1);
            try (ResultSet result = statement.executeQuery()) { return result.next() && result.getInt(1) > 0; }
        }
    }

    private java.util.List<String> indexColumns(String database, String index) throws Exception {
        try (Connection connection = openTestConnection(database);
             var statement = connection.prepareStatement("SELECT column_name FROM information_schema.statistics " +
                     "WHERE table_schema=DATABASE() AND table_name='management_users' AND index_name=? " +
                     "ORDER BY seq_in_index")) {
            statement.setString(1, index);
            try (ResultSet result = statement.executeQuery()) {
                java.util.List<String> columns = new java.util.ArrayList<>();
                while (result.next()) columns.add(result.getString(1));
                return columns;
            }
        }
    }

    private boolean foreignKeyExists(String database) throws Exception {
        try (Connection connection = openTestConnection(database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) FROM information_schema.key_column_usage " +
                     "WHERE table_schema=DATABASE() AND table_name='management_users' " +
                     "AND constraint_name='fk_management_users_organization' AND column_name='organization_id' " +
                     "AND referenced_table_name='organizations' AND referenced_column_name='id'")) {
            return result.next() && result.getInt(1) == 1;
        }
    }

    private boolean hasOrganizationDuplicates(String database) throws Exception {
        try (Connection connection = openTestConnection(database);
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT organization_id FROM management_users " +
                     "WHERE organization_id IS NOT NULL GROUP BY organization_id HAVING COUNT(*) > 1 LIMIT 1")) {
            return result.next();
        }
    }

    private boolean historySuccess(String database, String version) throws Exception {
        try (Connection connection = openTestConnection(database);
             var statement = connection.prepareStatement("SELECT success FROM flyway_schema_history WHERE version=?")) {
            statement.setString(1, version);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getBoolean(1);
            }
        }
    }

    private boolean historyExists(String database, String version) throws Exception {
        try (Connection connection = openTestConnection(database);
             var statement = connection.prepareStatement("SELECT COUNT(*) FROM flyway_schema_history WHERE version=?")) {
            statement.setString(1, version);
            try (ResultSet result = statement.executeQuery()) { return result.next() && result.getInt(1) == 1; }
        }
    }

    private long userCountForOrganization(String database, String slug) throws Exception {
        try (Connection connection = openTestConnection(database);
             var statement = connection.prepareStatement("SELECT COUNT(*) FROM management_users u " +
                     "JOIN organizations o ON o.id=u.organization_id WHERE o.slug=?")) {
            statement.setString(1, slug);
            try (ResultSet result = statement.executeQuery()) { return result.next() ? result.getLong(1) : -1; }
        }
    }

    private String databaseUrl(String database) {
        if (!TEST_DATABASE.equals(database) || database.equalsIgnoreCase("gatekeeper_management")) {
            throw new IllegalArgumentException("MySQL integration tests may target only " + TEST_DATABASE);
        }
        int queryIndex = serverUrl.indexOf('?');
        String base = queryIndex < 0 ? serverUrl : serverUrl.substring(0, queryIndex);
        String query = queryIndex < 0 ? "" : serverUrl.substring(queryIndex);
        return (base.endsWith("/") ? base + database : base + "/" + database) + query;
    }

    @FunctionalInterface
    private interface SqlWork { void run(String database) throws Exception; }
}
