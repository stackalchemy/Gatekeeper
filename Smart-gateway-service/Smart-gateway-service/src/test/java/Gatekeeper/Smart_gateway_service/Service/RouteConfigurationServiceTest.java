package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Configuration.RouteConfigurationProperties;
import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.HeaderRuleConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RouteConfigurationServiceTest {
    private static final long ORGANIZATION_ID = 42L;

    @Mock ManagementServiceClient client;
    private RouteRegistry registry;
    private RouteConfigurationService service;

    @BeforeEach
    void setUp() {
        registry = new RouteRegistry();
        service = new RouteConfigurationService(client, registry, new RouteConfigurationProperties(ORGANIZATION_ID, 30000));
    }

    @Test
    void initialLoadFetchesConfiguredOrganizationAndPublishesMultipleRoutes() {
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenReturn(List.of(route(1, "orders"), route(2, "users")));
        service.refreshRoutes();
        assertThat(registry.allRoutes()).extracting(ApiRouteConfiguration::routeId).containsExactly("orders", "users");
        verify(client).getActiveRoutes(ORGANIZATION_ID);
    }

    @Test
    void emptyConfigurationReplacesRegistryWithEmptyCollection() {
        registry.replaceAll(List.of(route(1, "old")));
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenReturn(List.of());
        service.refreshRoutes();
        assertThat(registry.allRoutes()).isEmpty();
    }

    @Test
    void failedInitialFetchLeavesRegistryEmpty() {
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenThrow(new IllegalStateException("offline"));
        assertThatThrownBy(service::refreshRoutes).isInstanceOf(IllegalStateException.class);
        assertThat(registry.allRoutes()).isEmpty();
    }

    @Test
    void successfulRefreshReplacesThePreviousConfiguration() {
        registry.replaceAll(List.of(route(1, "old")));
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenReturn(List.of(route(2, "new")));
        service.refreshRoutes();
        assertThat(registry.allRoutes()).extracting(ApiRouteConfiguration::routeId).containsExactly("new");
    }

    @Test
    void failedRefreshRetainsPreviousValidRoutes() {
        registry.replaceAll(List.of(route(1, "stable")));
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenThrow(new IllegalStateException("offline"));
        assertThatThrownBy(service::refreshRoutes).isInstanceOf(IllegalStateException.class);
        assertThat(registry.allRoutes()).extracting(ApiRouteConfiguration::routeId).containsExactly("stable");
    }

    @Test
    void invalidRouteRejectsWholeResponseAndDoesNotPublishPartialData() {
        registry.replaceAll(List.of(route(1, "stable")));
        ApiRouteConfiguration invalid = new ApiRouteConfiguration(3L, ORGANIZATION_ID, "broken", "Broken", "/broken",
                "not-a-url", null, 10, 1000, false, true, 1, List.of("GET"), List.of(), null, null);
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenReturn(List.of(route(2, "valid"), invalid));
        assertThatThrownBy(service::refreshRoutes).isInstanceOf(IllegalArgumentException.class);
        assertThat(registry.allRoutes()).extracting(ApiRouteConfiguration::routeId).containsExactly("stable");
    }

    @Test
    void unsafeBackendUrlsAndTraversalPrefixesAreRejectedBeforePublication() {
        registry.replaceAll(List.of(route(1, "stable")));
        List<ApiRouteConfiguration> invalidRoutes = List.of(
                new ApiRouteConfiguration(3L, ORGANIZATION_ID, "unsafe-url", "Unsafe URL", "/unsafe-url",
                        "https://user:password@backend.example.test?token=value", null, 10, 1000,
                        false, true, 1, List.of("GET"), List.of(), null, null),
                new ApiRouteConfiguration(4L, ORGANIZATION_ID, "literal-traversal", "Literal traversal", "/literal",
                        "https://backend.example.test", "/api/../admin", 10, 1000,
                        false, true, 1, List.of("GET"), List.of(), null, null),
                new ApiRouteConfiguration(5L, ORGANIZATION_ID, "encoded-traversal", "Encoded traversal", "/encoded",
                        "https://backend.example.test", "/api/%2e%2e/admin", 10, 1000,
                        false, true, 1, List.of("GET"), List.of(), null, null),
                new ApiRouteConfiguration(6L, ORGANIZATION_ID, "encoded-route-traversal", "Encoded route traversal", "/api/%2e%2e/admin",
                        "https://backend.example.test", null, 10, 1000,
                        false, true, 1, List.of("GET"), List.of(), null, null),
                new ApiRouteConfiguration(7L, ORGANIZATION_ID, "base-traversal", "Base traversal", "/base",
                        "https://backend.example.test/api/%2e%2e/admin", null, 10, 1000,
                        false, true, 1, List.of("GET"), List.of(), null, null));
        for (ApiRouteConfiguration invalid : invalidRoutes) {
            when(client.getActiveRoutes(ORGANIZATION_ID)).thenReturn(List.of(route(2, "valid"), invalid));
            assertThatThrownBy(service::refreshRoutes).as("invalid route %s", invalid.routeId())
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(registry.allRoutes()).extracting(ApiRouteConfiguration::routeId).containsExactly("stable");
    }

    @Test
    void rejectsRoutesForAnotherOrganization() {
        ApiRouteConfiguration wrongOrganization = route(1, "wrong");
        wrongOrganization = new ApiRouteConfiguration(wrongOrganization.id(), 99L, wrongOrganization.routeId(), wrongOrganization.name(),
                wrongOrganization.pathPattern(), wrongOrganization.targetBaseUrl(), wrongOrganization.targetPathPrefix(),
                wrongOrganization.requestsPerMinute(), wrongOrganization.responseTimeoutMs(), wrongOrganization.idempotencyEnabled(),
                wrongOrganization.active(), wrongOrganization.configurationVersion(), wrongOrganization.allowedMethods(),
                wrongOrganization.headerRules(), wrongOrganization.createdAt(), wrongOrganization.updatedAt());
        when(client.getActiveRoutes(ORGANIZATION_ID)).thenReturn(List.of(wrongOrganization));
        assertThatThrownBy(service::refreshRoutes).isInstanceOf(IllegalArgumentException.class);
        assertThat(registry.allRoutes()).isEmpty();
    }

    @Test
    void registryReplacementIsAtomicAndReturnedRoutesAreReadOnly() throws Exception {
        List<ApiRouteConfiguration> first = List.of(route(1, "a"), route(2, "b"));
        List<ApiRouteConfiguration> second = List.of(route(3, "c"), route(4, "d"));
        registry.replaceAll(first);
        List<ApiRouteConfiguration> view = registry.allRoutes();
        assertThatThrownBy(() -> view.add(route(5, "e"))).isInstanceOf(UnsupportedOperationException.class);

        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch start = new CountDownLatch(1);
        Thread writer = new Thread(() -> {
            try {
                start.await();
                for (int i = 0; i < 1000; i++) registry.replaceAll(i % 2 == 0 ? second : first);
            } catch (Throwable error) { failure.set(error); }
        });
        Thread reader = new Thread(() -> {
            try {
                start.await();
                for (int i = 0; i < 1000; i++) {
                    List<String> ids = registry.allRoutes().stream().map(ApiRouteConfiguration::routeId).toList();
                    if (!ids.equals(List.of("a", "b")) && !ids.equals(List.of("c", "d"))) {
                        throw new AssertionError("Observed a partial route snapshot: " + ids);
                    }
                }
            } catch (Throwable error) { failure.set(error); }
        });
        writer.start(); reader.start(); start.countDown(); writer.join(); reader.join();
        assertThat(failure.get()).isNull();
    }

    @Test
    void registrySupportsRouteIdentifierLookups() {
        ApiRouteConfiguration route = route(8, "orders");
        registry.replaceAll(List.of(route));
        assertThat(registry.findByRouteId("orders")).contains(route);
        assertThat(registry.findById(8L)).contains(route);
    }

    private static ApiRouteConfiguration route(long id, String routeId) {
        return new ApiRouteConfiguration(id, ORGANIZATION_ID, routeId, "Route " + routeId, "/" + routeId,
                "https://backend.example.test", null, 60, 2500, false, true, 1,
                List.of("GET", "POST"), List.<HeaderRuleConfiguration>of(), LocalDateTime.now(), LocalDateTime.now());
    }
}
