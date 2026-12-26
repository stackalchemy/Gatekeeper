package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

@Component
public class RouteMatcher {
    private final RouteRegistry registry;

    public RouteMatcher(RouteRegistry registry) {
        this.registry = registry;
    }

    /**
     * Matches exact path strings only. The Management Service currently defines no template or wildcard
     * semantics, so unsupported pattern syntax is ignored. If multiple active routes have the same exact
     * path, an allowed-method match wins; ties are resolved by ascending routeId. A 405 result reports the
     * sorted union of methods configured for all routes at that exact path.
     */
    public RouteMatchResult match(String incomingMethod, String requestPath) {
        if (!validRequestPath(requestPath) || incomingMethod == null || incomingMethod.isBlank()) {
            return RouteMatchResult.notFound();
        }
        String method = incomingMethod.toUpperCase(Locale.ROOT);
        var snapshot = registry.allRoutes();
        var pathMatches = snapshot.stream()
                .filter(ApiRouteConfiguration::active)
                .filter(route -> isExactPathPattern(route.pathPattern()))
                .filter(route -> route.pathPattern().equals(requestPath))
                .sorted(Comparator.comparing(ApiRouteConfiguration::routeId, Comparator.nullsLast(String::compareTo)))
                .toList();
        if (pathMatches.isEmpty()) return RouteMatchResult.notFound();

        for (ApiRouteConfiguration route : pathMatches) {
            if (route.allowedMethods() != null && route.allowedMethods().stream()
                    .anyMatch(allowed -> allowed != null && allowed.equalsIgnoreCase(method))) {
                return RouteMatchResult.matched(route);
            }
        }
        Set<String> allowed = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (ApiRouteConfiguration route : pathMatches) {
            if (route.allowedMethods() != null) route.allowedMethods().stream()
                    .filter(value -> value != null && !value.isBlank()).forEach(value -> allowed.add(value.toUpperCase(Locale.ROOT)));
        }
        return RouteMatchResult.methodNotAllowed(allowed);
    }

    private static boolean validRequestPath(String path) {
        return path != null && path.startsWith("/") && path.chars().noneMatch(Character::isWhitespace)
                && path.indexOf('?') < 0 && path.indexOf('#') < 0 && path.indexOf('\\') < 0;
    }

    private static boolean isExactPathPattern(String pattern) {
        return validRequestPath(pattern) && pattern.indexOf('{') < 0 && pattern.indexOf('}') < 0
                && pattern.indexOf('*') < 0;
    }
}
