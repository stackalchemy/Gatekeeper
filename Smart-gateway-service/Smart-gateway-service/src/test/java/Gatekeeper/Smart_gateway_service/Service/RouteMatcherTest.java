package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.HeaderRuleConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class RouteMatcherTest {
    private RouteRegistry registry;
    private RouteMatcher matcher;

    @BeforeEach
    void setUp() {
        registry = new RouteRegistry();
        matcher = new RouteMatcher(registry);
    }

    @Test
    void matchesAnExactPath() {
        registry.replaceAll(List.of(route(1, "users", "/api/users", true, "GET")));
        RouteMatchResult result = matcher.match("GET", "/api/users");
        assertThat(result.status()).isEqualTo(RouteMatchResult.Status.MATCHED);
        assertThat(result.route().routeId()).isEqualTo("users");
    }

    @Test
    void exactPathTakesPrecedenceOverUnsupportedVariablePattern() {
        registry.replaceAll(List.of(
                route(1, "user-by-id", "/api/users/{id}", true, "GET"),
                route(2, "current-user", "/api/users/me", true, "GET")));
        RouteMatchResult result = matcher.match("GET", "/api/users/me");
        assertThat(result.status()).isEqualTo(RouteMatchResult.Status.MATCHED);
        assertThat(result.route().routeId()).isEqualTo("current-user");
        assertThat(matcher.match("GET", "/api/users/42").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
    }

    @Test
    void noMatchingRouteReturnsNotFound() {
        registry.replaceAll(List.of(route(1, "users", "/api/users", true, "GET")));
        assertThat(matcher.match("GET", "/api/teams").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
    }

    @Test
    void allowsConfiguredMethodCaseInsensitively() {
        registry.replaceAll(List.of(route(1, "users", "/api/users", true, "GET", "POST")));
        assertThat(matcher.match("get", "/api/users").status()).isEqualTo(RouteMatchResult.Status.MATCHED);
    }

    @Test
    void disallowedMethodReturns405ResultAndAllowedMethods() {
        registry.replaceAll(List.of(route(1, "users", "/api/users", true, "GET", "POST")));
        RouteMatchResult result = matcher.match("DELETE", "/api/users");
        assertThat(result.status()).isEqualTo(RouteMatchResult.Status.METHOD_NOT_ALLOWED);
        assertThat(result.route()).isNull();
        assertThat(result.allowedMethods()).containsExactly("GET", "POST");
    }

    @Test
    void samePathRoutesPreferAllowedMethodThenLexicographicallySmallestRouteId() {
        registry.replaceAll(List.of(
                route(1, "z-read", "/api/shared", true, "GET"),
                route(2, "b-write", "/api/shared", true, "POST"),
                route(3, "a-read", "/api/shared", true, "GET")));
        assertThat(matcher.match("GET", "/api/shared").route().routeId()).isEqualTo("a-read");
        assertThat(matcher.match("POST", "/api/shared").route().routeId()).isEqualTo("b-write");
        assertThat(matcher.match("DELETE", "/api/shared").allowedMethods()).containsExactly("GET", "POST");
    }

    @Test
    void inactiveRoutesAreExcluded() {
        registry.replaceAll(List.of(route(1, "inactive", "/api/inactive", false, "GET")));
        assertThat(matcher.match("GET", "/api/inactive").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
    }

    @Test
    void emptyRegistryReturnsNotFound() {
        assertThat(matcher.match("GET", "/api/users").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
    }

    @Test
    void malformedAndUnsupportedPatternsAreIgnored() {
        registry.replaceAll(List.of(
                route(1, "variable", "/api/{id}", true, "GET"),
                route(2, "wildcard", "/api/**", true, "GET"),
                route(3, "malformed", "api/missing-leading-slash", true, "GET")));
        assertThat(matcher.match("GET", "/api/123").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
        assertThat(matcher.match("GET", "/api/users").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
        assertThat(matcher.match("GET", "api/missing-leading-slash").status()).isEqualTo(RouteMatchResult.Status.NOT_FOUND);
    }

    @Test
    void registryRefreshDuringMatchingExposesOnlyCompleteSnapshots() throws Exception {
        registry.replaceAll(List.of(route(1, "old", "/shared", true, "GET")));
        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch start = new CountDownLatch(1);
        Thread writer = new Thread(() -> {
            try {
                start.await();
                for (int i = 0; i < 2000; i++) {
                    registry.replaceAll(List.of(route(i + 2L, "new-" + i, "/shared", true, "GET")));
                }
            } catch (Throwable error) { failure.set(error); }
        });
        Thread reader = new Thread(() -> {
            try {
                start.await();
                for (int i = 0; i < 2000; i++) {
                    RouteMatchResult result = matcher.match("GET", "/shared");
                    if (result.status() != RouteMatchResult.Status.MATCHED || result.route() == null) {
                        throw new AssertionError("Matcher observed an incomplete registry snapshot");
                    }
                }
            } catch (Throwable error) { failure.set(error); }
        });
        writer.start(); reader.start(); start.countDown(); writer.join(); reader.join();
        assertThat(failure.get()).isNull();
    }

    private static ApiRouteConfiguration route(long id, String routeId, String path, boolean active, String... methods) {
        return new ApiRouteConfiguration(id, 42L, routeId, "Route " + routeId, path,
                "https://backend.example.test", null, 60, 2000, false, active, 1,
                List.of(methods), List.<HeaderRuleConfiguration>of(), LocalDateTime.now(), LocalDateTime.now());
    }
}
