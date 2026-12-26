package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.Configuration.ConsumerStatusProperties;
import Gatekeeper.Smart_gateway_service.Exception.ConsumerStatusUnavailableException;
import Gatekeeper.Smart_gateway_service.Exception.ManagementServiceException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

import java.util.concurrent.ConcurrentHashMap;

@Service
public class RouteAuthorizationService {
    private final ManagementServiceClient management;
    private final long cacheTtlNanos;
    private final ConcurrentHashMap<ConsumerKey, CachedStatus> cache = new ConcurrentHashMap<>();

    public RouteAuthorizationService(ManagementServiceClient management, ConsumerStatusProperties properties) {
        this.management = management;
        this.cacheTtlNanos = java.util.concurrent.TimeUnit.MILLISECONDS.toNanos(properties.cacheTtlMs());
    }

    public boolean mayAccess(Jwt principal, ApiRouteConfiguration route) {
        if (principal == null || route == null || !"API_CONSUMER".equals(principal.getClaimAsString("role"))
                || !"api_consumer".equals(principal.getClaimAsString("token_use"))) return false;
        Long consumerId = positiveLong(principal.getClaim("consumer_id"));
        Long organizationId = positiveLong(principal.getClaim("organization_id"));
        return consumerId != null && organizationId != null && organizationId.equals(route.organizationId())
                && isActive(consumerId, organizationId);
    }

    private boolean isActive(Long consumerId, Long organizationId) {
        ConsumerKey key = new ConsumerKey(consumerId, organizationId);
        long now = System.nanoTime();
        CachedStatus current = cache.get(key);
        if (current != null && now < current.expiresAtNanos()) return current.active();
        try {
            boolean active = management.isApiConsumerActive(consumerId, organizationId);
            if (cacheTtlNanos > 0) cache.put(key, new CachedStatus(active, now + cacheTtlNanos));
            else cache.remove(key);
            return active;
        } catch (ManagementServiceException unavailable) {
            cache.remove(key);
            throw new ConsumerStatusUnavailableException(unavailable);
        }
    }

    private static Long positiveLong(Object claim) {
        if (claim instanceof Number number && number.longValue() > 0) return number.longValue();
        return null;
    }

    private record ConsumerKey(Long consumerId, Long organizationId) { }
    private record CachedStatus(boolean active, long expiresAtNanos) { }
}
