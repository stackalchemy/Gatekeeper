package db.migration;

import Gatekeeper.API_management_Service.Configuration.TenantAdminIndexPreparationCallback;
import org.flywaydb.core.api.migration.BaseJavaMigration;
import org.flywaydb.core.api.migration.Context;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Locale;
import java.util.Map;

/** Restores V1's organization uniqueness without changing or removing management-user rows. */
public class V3__restore_one_tenant_admin_per_organization extends BaseJavaMigration {
    private static final String UNIQUE_INDEX = "uk_management_users_organization";
    private static final String SUPPORT_INDEX = "ix_management_users_org_fk";

    @Override
    public boolean canExecuteInTransaction() {
        return false;
    }

    @Override
    public void migrate(Context context) throws Exception {
        Connection connection = context.getConnection();
        if (!connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql")) {
            throw new SQLException("V3 requires MySQL");
        }

        TenantAdminIndexPreparationCallback.assertNoOrganizationDuplicates(connection);
        TenantAdminIndexPreparationCallback.assertOrganizationForeignKey(connection);
        Map<String, TenantAdminIndexPreparationCallback.IndexDefinition> indexes =
                TenantAdminIndexPreparationCallback.indexes(connection);
        TenantAdminIndexPreparationCallback.IndexDefinition unique = indexes.get(UNIQUE_INDEX);
        TenantAdminIndexPreparationCallback.IndexDefinition support = indexes.get(SUPPORT_INDEX);
        TenantAdminIndexPreparationCallback.requireExpectedIndex(unique, UNIQUE_INDEX, true);
        TenantAdminIndexPreparationCallback.requireExpectedIndex(support, SUPPORT_INDEX, false);

        if (unique == null) {
            execute(connection, "ALTER TABLE management_users ADD UNIQUE INDEX " + UNIQUE_INDEX + " (organization_id)");
        }
        Map<String, TenantAdminIndexPreparationCallback.IndexDefinition> afterUnique =
                TenantAdminIndexPreparationCallback.indexes(connection);
        TenantAdminIndexPreparationCallback.requireExpectedIndex(afterUnique.get(UNIQUE_INDEX), UNIQUE_INDEX, true);
        TenantAdminIndexPreparationCallback.requireExpectedIndex(afterUnique.get(SUPPORT_INDEX), SUPPORT_INDEX, false);
        if (afterUnique.get(SUPPORT_INDEX) != null) {
            execute(connection, "ALTER TABLE management_users DROP INDEX " + SUPPORT_INDEX);
        }

        Map<String, TenantAdminIndexPreparationCallback.IndexDefinition> finalIndexes =
                TenantAdminIndexPreparationCallback.indexes(connection);
        TenantAdminIndexPreparationCallback.requireExpectedIndex(finalIndexes.get(UNIQUE_INDEX), UNIQUE_INDEX, true);
        if (finalIndexes.get(UNIQUE_INDEX) == null || finalIndexes.containsKey(SUPPORT_INDEX)) {
            throw new SQLException("V3 did not reach the expected unique-index state");
        }
        TenantAdminIndexPreparationCallback.assertOrganizationForeignKey(connection);
    }

    private void execute(Connection connection, String sql) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }
}
