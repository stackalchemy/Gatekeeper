package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.Routes.ApiRouteResponse;
import Gatekeeper.API_management_Service.Service.ApiRouteService;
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
    private final ApiRouteService routes; private final ManagementPrincipalResolver principals;
    public GatewayConfigurationController(ApiRouteService routes,ManagementPrincipalResolver principals){this.routes=routes;this.principals=principals;}

    @GetMapping("/{organizationId}/routes")
    public List<ApiRouteResponse> activeRoutes(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId){return routes.findActive(principals.resolve(jwt),organizationId).stream().map(ApiRouteResponse::from).toList();}

    @GetMapping("/{organizationId}/routes/{routeId}")
    public ApiRouteResponse activeRoute(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){
        return routes.find(principals.resolve(jwt),organizationId,routeId).map(ApiRouteResponse::from)
                .orElseThrow(()->new Gatekeeper.API_management_Service.Exception.ResourceNotFoundException("Active route does not exist"));
    }
}
