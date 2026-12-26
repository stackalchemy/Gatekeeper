package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.HeaderRuleConfiguration;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

@Component
public class RouteRegistry {
    private record Snapshot(List<ApiRouteConfiguration> routes,
                            Map<String, ApiRouteConfiguration> byRouteId,
                            Map<Long, ApiRouteConfiguration> byId) { }

    private final AtomicReference<Snapshot> current = new AtomicReference<>(new Snapshot(List.of(), Map.of(), Map.of()));

    public List<ApiRouteConfiguration> allRoutes() {
        return current.get().routes();
    }

    public Optional<ApiRouteConfiguration> findByRouteId(String routeId) {
        return Optional.ofNullable(current.get().byRouteId().get(routeId));
    }

    public Optional<ApiRouteConfiguration> findById(Long id) {
        return Optional.ofNullable(current.get().byId().get(id));
    }

    public int size() {
        return current.get().routes().size();
    }

    public void replaceAll(Collection<ApiRouteConfiguration> routes) {
        if (routes == null) throw new IllegalArgumentException("Route collection is required");
        List<ApiRouteConfiguration> immutableRoutes = routes.stream().map(RouteRegistry::immutableCopy).toList();
        Map<String, ApiRouteConfiguration> byRouteId = new HashMap<>();
        Map<Long, ApiRouteConfiguration> byId = new HashMap<>();
        for (ApiRouteConfiguration route : immutableRoutes) {
            if (route == null) throw new IllegalArgumentException("Route entries cannot be null");
            if (route.routeId() != null && byRouteId.putIfAbsent(route.routeId(), route) != null) {
                throw new IllegalArgumentException("Route IDs must be unique");
            }
            if (route.id() != null && byId.putIfAbsent(route.id(), route) != null) {
                throw new IllegalArgumentException("Route database IDs must be unique");
            }
        }
        current.set(new Snapshot(immutableRoutes, Map.copyOf(byRouteId), Map.copyOf(byId)));
    }

    private static ApiRouteConfiguration immutableCopy(ApiRouteConfiguration route) {
        if (route == null) return null;
        List<String> methods = route.allowedMethods() == null ? null : List.copyOf(route.allowedMethods());
        List<HeaderRuleConfiguration> rules = route.headerRules() == null ? null : List.copyOf(route.headerRules());
        return new ApiRouteConfiguration(route.id(), route.organizationId(), route.routeId(), route.name(),
                route.pathPattern(), route.targetBaseUrl(), route.targetPathPrefix(), route.requestsPerMinute(),
                route.responseTimeoutMs(), route.idempotencyEnabled(), route.active(), route.configurationVersion(),
                methods, rules, route.createdAt(), route.updatedAt());
    }
}
