package Gatekeeper.API_management_Service.Migration;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

import java.sql.DriverManager;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ApiConsumerMigrationTest {
    @Test
    void v4CreatesApiConsumerTableWithUniqueClientIdAndOrganizationForeignKey() throws Exception {
        String url = "jdbc:h2:mem:api_consumer_migration_" + UUID.randomUUID().toString().replace("-", "")
                + ";MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (var connection = DriverManager.getConnection(url, "sa", ""); var statement = connection.createStatement()) {
            statement.execute("CREATE TABLE organizations (id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY)");
            Flyway.configure().dataSource(url, "sa", "").locations("classpath:db/migration")
                    .baselineOnMigrate(true).baselineVersion("3").load().migrate();

            statement.execute("INSERT INTO organizations DEFAULT VALUES");
            long organizationId;
            try (var result = statement.executeQuery("SELECT id FROM organizations")) {
                result.next(); organizationId = result.getLong(1);
            }
            statement.execute("INSERT INTO api_consumers (organization_id, client_id, secret_hash, enabled, created_at, updated_at) "
                    + "VALUES (" + organizationId + ", 'consumer-one', 'bcrypt-hash', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");

            assertThatThrownBy(() -> statement.execute("INSERT INTO api_consumers "
                    + "(organization_id, client_id, secret_hash, enabled, created_at, updated_at) "
                    + "VALUES (" + organizationId + ", 'consumer-one', 'another-hash', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"))
                    .isInstanceOf(java.sql.SQLException.class);
            assertThatThrownBy(() -> statement.execute("INSERT INTO api_consumers "
                    + "(organization_id, client_id, secret_hash, enabled, created_at, updated_at) "
                    + "VALUES (999999, 'consumer-two', 'bcrypt-hash', TRUE, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)"))
                    .isInstanceOf(java.sql.SQLException.class);
            try (var keys = connection.getMetaData().getImportedKeys(null, "PUBLIC", "API_CONSUMERS")) {
                assertThat(keys.next()).isTrue();
                assertThat(keys.getString("FK_NAME")).isEqualToIgnoringCase("fk_api_consumers_organization");
            }
            try (var result = statement.executeQuery("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLE_CONSTRAINTS "
                    + "WHERE TABLE_NAME='API_CONSUMERS' AND CONSTRAINT_NAME='UK_API_CONSUMERS_CLIENT_ID' "
                    + "AND CONSTRAINT_TYPE='UNIQUE'")) {
                result.next();
                assertThat(result.getInt(1)).isEqualTo(1);
            }
        }
    }
}
