package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.Routes.*;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.RouteHeaderRule;
import Gatekeeper.API_management_Service.Exception.ResourceNotFoundException;
import Gatekeeper.API_management_Service.Service.ApiRouteService;
import Gatekeeper.API_management_Service.Service.ManagementPrincipalResolver;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/routes")
@PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
public class ApiRouteController {
    private final ApiRouteService routes; private final ManagementPrincipalResolver principals;
    public ApiRouteController(ApiRouteService routes,ManagementPrincipalResolver principals){this.routes=routes;this.principals=principals;}

    @PostMapping
    public ResponseEntity<ApiRouteResponse> create(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@Valid @RequestBody RouteWriteRequest request){
        var route=routes.create(principals.resolve(jwt),organizationId,request.routeId(),request.name(),request.pathPattern(),request.targetBaseUrl(),request.targetPathPrefix(),request.requestsPerMinute(),request.responseTimeoutMs(),request.idempotencyEnabled(),request.allowedMethods(),rules(request));
        ApiRouteResponse response=ApiRouteResponse.from(route);return ResponseEntity.created(URI.create("/api/v1/organizations/"+organizationId+"/routes/"+response.routeId())).body(response);
    }

    @GetMapping
    public List<ApiRouteResponse> list(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId){return routes.findAllForManagement(principals.resolve(jwt),organizationId).stream().map(ApiRouteResponse::from).toList();}

    @GetMapping("/{routeId}")
    public ApiRouteResponse get(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){return routes.find(principals.resolve(jwt),organizationId,routeId).map(ApiRouteResponse::from).orElseThrow(()->new ResourceNotFoundException("Route does not exist in this organization"));}

    @PutMapping("/{routeId}")
    public ApiRouteResponse update(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId,@Valid @RequestBody RouteWriteRequest request){
        if(!routeId.equals(request.routeId())) throw new IllegalArgumentException("Route id in the request must match the path");
        return ApiRouteResponse.from(routes.update(principals.resolve(jwt),organizationId,routeId,request.name(),request.pathPattern(),request.targetBaseUrl(),request.targetPathPrefix(),request.requestsPerMinute(),request.responseTimeoutMs(),request.idempotencyEnabled(),request.allowedMethods(),rules(request)));
    }

    @PostMapping("/{routeId}/activate")
    public ApiRouteResponse activate(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){return ApiRouteResponse.from(routes.setActive(principals.resolve(jwt),organizationId,routeId,true));}

    @PostMapping("/{routeId}/deactivate")
    public ApiRouteResponse deactivate(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){return ApiRouteResponse.from(routes.setActive(principals.resolve(jwt),organizationId,routeId,false));}

    @DeleteMapping("/{routeId}")
    public ResponseEntity<Void> delete(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){routes.delete(principals.resolve(jwt),organizationId,routeId);return ResponseEntity.noContent().build();}

    @GetMapping("/{routeId}/versions")
    public List<RouteConfigurationVersionResponse> history(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@PathVariable String routeId){return routes.history(principals.resolve(jwt),organizationId,routeId).stream().map(RouteConfigurationVersionResponse::from).toList();}

    private List<RouteHeaderRule.Spec> rules(RouteWriteRequest request){return request.headerRules()==null?List.of():request.headerRules().stream().map(rule->new RouteHeaderRule.Spec(rule.operation(),rule.headerName(),rule.headerValue())).toList();}
}
