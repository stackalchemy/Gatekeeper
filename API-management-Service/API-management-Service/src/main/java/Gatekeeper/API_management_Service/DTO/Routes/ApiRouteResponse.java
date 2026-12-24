package Gatekeeper.API_management_Service.DTO.Routes;

import Gatekeeper.API_management_Service.Entity.ApiRoute;
import java.time.LocalDateTime;
import java.util.List;

public record ApiRouteResponse(Long id, Long organizationId, String routeId, String name,
                               String pathPattern, String targetBaseUrl, String targetPathPrefix,
                               int requestsPerMinute, int responseTimeoutMs, boolean idempotencyEnabled,
                               boolean active, int configurationVersion, List<String> allowedMethods,
                               List<HeaderRuleResponse> headerRules, LocalDateTime createdAt,
                               LocalDateTime updatedAt) {
    public static ApiRouteResponse from(ApiRoute route) {
        return new ApiRouteResponse(route.getId(), route.getOrganizationId(), route.getRouteId(), route.getName(),
                route.getPathPattern(), route.getTargetBaseUrl(), route.getTargetPathPrefix(), route.getRequestsPerMinute(),
                route.getResponseTimeoutMs(), route.isIdempotencyEnabled(), route.isActive(), route.getConfigurationVersion(),
                route.getAllowedMethods().stream().map(method -> method.getHttpMethod()).toList(),
                route.getHeaderRules().stream().map(HeaderRuleResponse::from).toList(), route.getCreatedAt(), route.getUpdatedAt());
    }
}
