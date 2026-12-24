package Gatekeeper.API_management_Service.Migration;

import Gatekeeper.API_management_Service.Configuration.TenantAdminIndexPreparationCallback;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.callback.Context;
import org.flywaydb.core.api.callback.Event;
import org.flywaydb.core.api.MigrationInfo;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class TenantAdminIndexPreparationCallbackTest {
    private final TenantAdminIndexPreparationCallback callback = new TenantAdminIndexPreparationCallback();

    @Test
    void supportsOnlyBeforeEachMigrateForVersionTwo() {
        Context context = mock(Context.class);
        MigrationInfo migration = mock(MigrationInfo.class);
        when(context.getMigrationInfo()).thenReturn(migration);
        when(migration.getVersion()).thenReturn(MigrationVersion.fromVersion("2"));
        assertThat(callback.supports(Event.BEFORE_EACH_MIGRATE, context)).isTrue();
        assertThat(callback.supports(Event.BEFORE_MIGRATE, context)).isFalse();
        when(migration.getVersion()).thenReturn(MigrationVersion.fromVersion("3"));
        assertThat(callback.supports(Event.BEFORE_EACH_MIGRATE, context)).isFalse();
    }
}
