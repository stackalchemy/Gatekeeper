package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Configuration.RouteConfigurationProperties;
import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.HeaderRuleConfiguration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class RouteConfigurationService {
    private static final Logger log = LoggerFactory.getLogger(RouteConfigurationService.class);
    private static final Set<String> METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "HEAD");
    private static final Set<String> FORBIDDEN_HEADERS = Set.of("authorization", "proxy-authorization", "cookie",
            "set-cookie", "x-api-key", "x-auth-token");

    private final ManagementServiceClient managementServiceClient;
    private final RouteRegistry routeRegistry;
    private final RouteConfigurationProperties properties;

    public RouteConfigurationService(ManagementServiceClient managementServiceClient, RouteRegistry routeRegistry,
                                     RouteConfigurationProperties properties) {
        this.managementServiceClient = managementServiceClient;
        this.routeRegistry = routeRegistry;
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void loadAtStartup() {
        refreshSafely();
    }

    @Scheduled(fixedDelayString = "${gatekeeper.route-configuration.refresh-interval-ms:30000}")
    public void scheduledRefresh() {
        refreshSafely();
    }

    public void refreshRoutes() {
        Long organizationId = properties.organizationId();
        if (organizationId == null || organizationId <= 0) {
            throw new IllegalStateException("A positive gateway organization ID is required");
        }
        List<ApiRouteConfiguration> fetched = managementServiceClient.getActiveRoutes(organizationId);
        validate(fetched, organizationId);
        routeRegistry.replaceAll(fetched);
    }

    private void refreshSafely() {
        try {
            refreshRoutes();
        } catch (RuntimeException failure) {
            log.warn("Route configuration refresh failed; the previous valid configuration remains active");
        }
    }

    private static void validate(List<ApiRouteConfiguration> routes, long organizationId) {
        if (routes == null) throw new IllegalArgumentException("Route response cannot be null");
        Set<String> routeIds = new HashSet<>();
        Set<Long> databaseIds = new HashSet<>();
        for (ApiRouteConfiguration route : routes) {
            validateRoute(route, organizationId, routeIds, databaseIds);
        }
    }

    private static void validateRoute(ApiRouteConfiguration route, long organizationId,
                                      Set<String> routeIds, Set<Long> databaseIds) {
        if (route == null) throw new IllegalArgumentException("Route response contains a null entry");
        if (route.id() == null || route.id() <= 0 || route.organizationId() == null
                || route.organizationId() != organizationId || route.routeId() == null
                || !route.routeId().matches("[A-Za-z0-9._-]{1,100}") || route.name() == null
                || route.name().isBlank() || route.name().length() > 150 || route.pathPattern() == null
                || !route.pathPattern().startsWith("/") || route.pathPattern().length() > 255
                || route.pathPattern().chars().anyMatch(Character::isWhitespace)
                || route.targetBaseUrl() == null || route.targetBaseUrl().length() > 512
                || route.requestsPerMinute() < 1 || route.responseTimeoutMs() < 1
                || route.configurationVersion() < 1 || !route.active()) {
            throw new IllegalArgumentException("Route response contains an invalid or inactive route");
        }
        validatePath(route.pathPattern(), "Route path pattern");
        URI target;
        try { target = URI.create(route.targetBaseUrl()); }
        catch (IllegalArgumentException invalid) { throw new IllegalArgumentException("Route target URL is invalid", invalid); }
        if (target.getHost() == null || target.getRawUserInfo() != null || target.getRawQuery() != null
                || target.getRawFragment() != null
                || !("http".equalsIgnoreCase(target.getScheme()) || "https".equalsIgnoreCase(target.getScheme()))) {
            throw new IllegalArgumentException("Route target URL must be an absolute HTTP(S) URL");
        }
        validatePath(target.getPath(), "Route target base path");
        validatePathPrefix(route.targetPathPrefix());
        if (!routeIds.add(route.routeId()) || !databaseIds.add(route.id())) {
            throw new IllegalArgumentException("Route response contains duplicate route identifiers");
        }
        validateMethods(route.allowedMethods());
        validateHeaderRules(route.headerRules());
    }

    private static void validatePathPrefix(String prefix) {
        if (prefix == null || prefix.isBlank()) return;
        validatePath(prefix, "Route target path prefix");
    }

    private static void validatePath(String path, String label) {
        if (path == null) return;
        if (path.chars().anyMatch(Character::isWhitespace) || path.indexOf('?') >= 0 || path.indexOf('#') >= 0
                || path.indexOf('\\') >= 0) {
            throw new IllegalArgumentException(label + " is invalid");
        }
        final String decodedPath;
        try {
            decodedPath = URI.create("http://path-validation.invalid/" + path).getPath();
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(label + " is invalid", invalid);
        }
        for (String segment : decodedPath.split("/")) {
            if (".".equals(segment) || "..".equals(segment)) {
                throw new IllegalArgumentException(label + " cannot traverse path segments");
            }
        }
    }

    private static void validateMethods(List<String> methods) {
        if (methods == null || methods.isEmpty()) throw new IllegalArgumentException("Route must allow at least one HTTP method");
        Set<String> seen = new HashSet<>();
        for (String method : methods) {
            if (method == null || !METHODS.contains(method.toUpperCase(Locale.ROOT)) || !seen.add(method.toUpperCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Route contains an invalid or duplicate HTTP method");
            }
        }
    }

    private static void validateHeaderRules(List<HeaderRuleConfiguration> rules) {
        if (rules == null) throw new IllegalArgumentException("Header rules collection is required");
        for (HeaderRuleConfiguration rule : rules) {
            if (rule == null || rule.executionOrder() < 0 || rule.operation() == null || rule.headerName() == null
                    || rule.headerName().isBlank() || FORBIDDEN_HEADERS.contains(rule.headerName().toLowerCase(Locale.ROOT))) {
                throw new IllegalArgumentException("Route contains an invalid or sensitive header rule");
            }
            if ("ADD".equals(rule.operation())) {
                if (rule.headerValue() == null || rule.headerValue().isBlank()) throw new IllegalArgumentException("ADD header rule requires a value");
            } else if ("REMOVE".equals(rule.operation())) {
                if (rule.headerValue() != null) throw new IllegalArgumentException("REMOVE header rule cannot have a value");
            } else {
                throw new IllegalArgumentException("Route contains an unsupported header rule operation");
            }
        }
    }
}
