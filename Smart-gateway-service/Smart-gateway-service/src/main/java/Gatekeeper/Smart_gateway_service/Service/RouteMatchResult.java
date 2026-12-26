package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;

import java.util.Set;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.TreeSet;

public record RouteMatchResult(Status status, ApiRouteConfiguration route, Set<String> allowedMethods) {
    public enum Status { MATCHED, NOT_FOUND, METHOD_NOT_ALLOWED }

    public RouteMatchResult {
        allowedMethods = allowedMethods == null ? Set.of()
                : Collections.unmodifiableSet(new LinkedHashSet<>(new TreeSet<>(allowedMethods)));
    }

    public static RouteMatchResult matched(ApiRouteConfiguration route) {
        return new RouteMatchResult(Status.MATCHED, route, Set.of());
    }

    public static RouteMatchResult notFound() {
        return new RouteMatchResult(Status.NOT_FOUND, null, Set.of());
    }

    public static RouteMatchResult methodNotAllowed(Set<String> allowedMethods) {
        return new RouteMatchResult(Status.METHOD_NOT_ALLOWED, null, allowedMethods);
    }
}
