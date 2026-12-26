package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import Gatekeeper.Smart_gateway_service.Configuration.ConsumerStatusProperties;
import org.mockito.Mockito;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteAuthorizationServiceTest {
    private final ManagementServiceClient management = Mockito.mock(ManagementServiceClient.class);
    private final RouteAuthorizationService authorization = new RouteAuthorizationService(management, new ConsumerStatusProperties(0));

    RouteAuthorizationServiceTest() { Mockito.when(management.isApiConsumerActive(7L, 42L)).thenReturn(true); }

    @Test
    void sameOrganizationApiConsumerCanAccessMatchedRoute() {
        assertThat(authorization.mayAccess(consumer(42L), route(42L))).isTrue();
    }

    @Test
    void differentOrganizationConsumerIsForbidden() {
        assertThat(authorization.mayAccess(consumer(99L), route(42L))).isFalse();
    }

    @Test
    void gatewayServiceTokenIsNotAnExternalConsumerIdentity() {
        assertThat(authorization.mayAccess(token("GATEWAY_SERVICE", "gateway_service", 42L), route(42L))).isFalse();
    }

    @Test
    void missingPrincipalIsNotAuthorized() {
        assertThat(authorization.mayAccess(null, route(42L))).isFalse();
    }

    @Test
    void disabledConsumerWithAlreadyIssuedTokenIsRejected() {
        Mockito.when(management.isApiConsumerActive(7L, 42L)).thenReturn(false);
        assertThat(authorization.mayAccess(consumer(42L), route(42L))).isFalse();
    }

    @Test
    void statusLookupFailureFailsClosed() {
        Mockito.when(management.isApiConsumerActive(7L, 42L)).thenThrow(
                new Gatekeeper.Smart_gateway_service.Exception.ManagementServiceException("unavailable"));
        assertThatThrownBy(() -> authorization.mayAccess(consumer(42L), route(42L)))
                .isInstanceOf(Gatekeeper.Smart_gateway_service.Exception.ConsumerStatusUnavailableException.class);
    }

    @Test
    void statusIsCachedForConfiguredShortWindow() {
        ManagementServiceClient cachedClient = Mockito.mock(ManagementServiceClient.class);
        Mockito.when(cachedClient.isApiConsumerActive(7L, 42L)).thenReturn(true);
        RouteAuthorizationService cached = new RouteAuthorizationService(cachedClient, new ConsumerStatusProperties(30_000));
        assertThat(cached.mayAccess(consumer(42L), route(42L))).isTrue();
        assertThat(cached.mayAccess(consumer(42L), route(42L))).isTrue();
        Mockito.verify(cachedClient, Mockito.times(1)).isApiConsumerActive(7L, 42L);
    }

    private static Jwt consumer(long organizationId) { return token("API_CONSUMER", "api_consumer", organizationId); }

    private static Jwt token(String role, String usage, long organizationId) {
        return Jwt.withTokenValue("test").header("alg", "RS256").subject("consumer")
                .issuedAt(Instant.now().minusSeconds(1)).expiresAt(Instant.now().plusSeconds(60))
                .claim("role", role).claim("token_use", usage).claim("consumer_id", 7L)
                .claim("organization_id", organizationId).build();
    }

    private static ApiRouteConfiguration route(long organizationId) {
        return new ApiRouteConfiguration(1L, organizationId, "orders", "Orders", "/orders", "http://backend.example.test",
                null, 60, 1000, false, true, 1, List.of("GET"), List.of(), LocalDateTime.now(), LocalDateTime.now());
    }
}
