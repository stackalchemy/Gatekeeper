package Gatekeeper.API_management_Service.Configuration;

import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Callback;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.springframework.stereotype.Component;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Prepares the FK supporting index only for the V2 migration that drops the unique index. */
@Component
public final class TenantAdminIndexPreparationCallback implements Callback {
    static final String UNIQUE_INDEX = "uk_management_users_organization";
    static final String SUPPORT_INDEX = "ix_management_users_org_fk";

    @Override
    public boolean supports(Event event, Context context) {
        return event == Event.BEFORE_EACH_MIGRATE
                && context.getMigrationInfo() != null
                && context.getMigrationInfo().getVersion() != null
                && MigrationVersion.fromVersion("2").equals(context.getMigrationInfo().getVersion());
    }

    @Override
    public boolean canHandleInTransaction(Event event, Context context) {
        return false;
    }

    @Override
    public void handle(Event event, Context context) {
        try {
            Connection connection = context.getConnection();
            if (!connection.getMetaData().getDatabaseProductName().toLowerCase(Locale.ROOT).contains("mysql")) {
                throw new IllegalStateException("The V2 tenant-admin index callback requires MySQL");
            }
            assertOrganizationForeignKey(connection);
            assertNoOrganizationDuplicates(connection);
            Map<String, IndexDefinition> indexes = indexes(connection);
            IndexDefinition unique = indexes.get(UNIQUE_INDEX);
            IndexDefinition support = indexes.get(SUPPORT_INDEX);
            requireExpectedIndex(unique, UNIQUE_INDEX, true);
            requireExpectedIndex(support, SUPPORT_INDEX, false);

            if (support == null) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("ALTER TABLE management_users ADD INDEX " + SUPPORT_INDEX + " (organization_id)");
                }
            }
            if (unique == null) {
                try (Statement statement = connection.createStatement()) {
                    statement.execute("ALTER TABLE management_users ADD UNIQUE INDEX " + UNIQUE_INDEX + " (organization_id)");
                }
            }
            Map<String, IndexDefinition> prepared = indexes(connection);
            requireExpectedIndex(prepared.get(UNIQUE_INDEX), UNIQUE_INDEX, true);
            requireExpectedIndex(prepared.get(SUPPORT_INDEX), SUPPORT_INDEX, false);
            assertOrganizationForeignKey(connection);
        } catch (SQLException exception) {
            throw new IllegalStateException("Unable to prepare management_users indexes before V2", exception);
        }
    }

    @Override
    public String getCallbackName() {
        return "Prepare management_users organization index before V2";
    }

    public static void assertNoOrganizationDuplicates(Connection connection) throws SQLException {
        List<String> duplicates = new ArrayList<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT organization_id, COUNT(*) AS user_count " +
                     "FROM management_users WHERE organization_id IS NOT NULL " +
                     "GROUP BY organization_id HAVING COUNT(*) > 1 ORDER BY organization_id")) {
            while (result.next()) {
                duplicates.add(result.getLong("organization_id") + " (" + result.getLong("user_count") + " users)");
            }
        }
        if (!duplicates.isEmpty()) {
            throw new IllegalStateException("Cannot restore one-user-per-organization uniqueness; duplicate organization IDs: " + String.join(", ", duplicates));
        }
    }

    public static void assertOrganizationForeignKey(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT COUNT(*) AS fk_count FROM information_schema.key_column_usage " +
                     "WHERE table_schema = DATABASE() AND table_name = 'management_users' " +
                     "AND constraint_name = 'fk_management_users_organization' " +
                     "AND column_name = 'organization_id' AND referenced_table_name = 'organizations' " +
                     "AND referenced_column_name = 'id'")) {
            if (!result.next() || result.getInt("fk_count") != 1) {
                throw new IllegalStateException("Expected foreign key fk_management_users_organization was not found");
            }
        }
    }

    public static Map<String, IndexDefinition> indexes(Connection connection) throws SQLException {
        Map<String, List<String>> columns = new LinkedHashMap<>();
        Map<String, Boolean> unique = new LinkedHashMap<>();
        try (Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery("SELECT index_name, non_unique, column_name, seq_in_index " +
                     "FROM information_schema.statistics WHERE table_schema = DATABASE() " +
                     "AND table_name = 'management_users' ORDER BY index_name, seq_in_index")) {
            while (result.next()) {
                String name = result.getString("index_name");
                columns.computeIfAbsent(name, ignored -> new ArrayList<>()).add(result.getString("column_name"));
                unique.put(name, result.getInt("non_unique") == 0);
            }
        }
        Map<String, IndexDefinition> result = new LinkedHashMap<>();
        columns.forEach((name, indexedColumns) -> result.put(name,
                new IndexDefinition(Boolean.TRUE.equals(unique.get(name)), List.copyOf(indexedColumns))));
        return result;
    }

    public static void requireExpectedIndex(IndexDefinition index, String name, boolean unique) {
        if (index != null && (index.unique() != unique || !index.columns().equals(List.of("organization_id")))) {
            throw new IllegalStateException("Index " + name + " exists with an unexpected definition: " + index);
        }
    }

    public record IndexDefinition(boolean unique, List<String> columns) {}
}
