package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.Routes.ApiRouteResponse;
import Gatekeeper.API_management_Service.Service.ApiRouteService;
import Gatekeeper.API_management_Service.Service.ApiConsumerService;
import Gatekeeper.API_management_Service.Service.ManagementPrincipalResolver;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/gateway/configurations")
@PreAuthorize("hasRole('GATEWAY_SERVICE')")
public class GatewayConfigurationController {
    private final ApiRouteService routes; private final ManagementPrincipalResolver principals; private final ApiConsumerService consumers;
    public GatewayConfigurationController(ApiRouteService routes,ManagementPrincipalResolver principals,ApiConsumerService consumers){this.routes=routes;this.principals=principals;this.consumers=consumers;}

    @GetMapping("/{organizationId}/routes")
    public List<ApiRouteResponse> activeRoutes(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId){return routes.findActive(principals.resolve(jwt),organizationId).stream().map(ApiRouteResponse::from).toList();}

    @GetMapping("/{organizationId}/routes/{routeId}")
    public ApiRouteResponse activeRoute(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){
        return routes.find(principals.resolve(jwt),organizationId,routeId).map(ApiRouteResponse::from)
                .orElseThrow(()->new Gatekeeper.API_management_Service.Exception.ResourceNotFoundException("Active route does not exist"));
    }

    @GetMapping("/{organizationId}/api-consumers/{consumerId}/status")
    public ApiConsumerStatusResponse consumerStatus(@PathVariable Long organizationId, @PathVariable Long consumerId) {
        return new ApiConsumerStatusResponse(consumerId, organizationId,
                consumers.isActiveForOrganization(consumerId, organizationId));
    }

    public record ApiConsumerStatusResponse(Long consumerId, Long organizationId, boolean active) { }
}
