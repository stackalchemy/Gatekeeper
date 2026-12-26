package Gatekeeper.Smart_gateway_service.Controller;

import Gatekeeper.Smart_gateway_service.DTO.GatewayErrorResponse;
import Gatekeeper.Smart_gateway_service.Service.BackendForwardingService;
import Gatekeeper.Smart_gateway_service.Service.RouteMatchResult;
import Gatekeeper.Smart_gateway_service.Service.RouteMatcher;
import Gatekeeper.Smart_gateway_service.Service.RouteAuthorizationService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collections;
import java.util.Enumeration;
import java.util.List;

@RestController
public class GatewayController {
    private final RouteMatcher routeMatcher;
    private final BackendForwardingService forwardingService;
    private final RouteAuthorizationService routeAuthorization;

    public GatewayController(RouteMatcher routeMatcher, BackendForwardingService forwardingService,
                             RouteAuthorizationService routeAuthorization) {
        this.routeMatcher = routeMatcher;
        this.forwardingService = forwardingService;
        this.routeAuthorization = routeAuthorization;
    }

    @RequestMapping(path = "/**", method = {RequestMethod.GET, RequestMethod.POST, RequestMethod.PUT,
            RequestMethod.PATCH, RequestMethod.DELETE, RequestMethod.OPTIONS, RequestMethod.HEAD})
    public ResponseEntity<?> forward(HttpServletRequest request, @RequestBody(required = false) byte[] body,
                                     @AuthenticationPrincipal Jwt principal) {
        String requestPath = request.getRequestURI().substring(request.getContextPath().length());
        RouteMatchResult match = routeMatcher.match(request.getMethod(), requestPath);
        if (match.status() == RouteMatchResult.Status.NOT_FOUND) {
            return ResponseEntity.status(404).body(new GatewayErrorResponse(404, "ROUTE_NOT_FOUND", "No route matches this request", List.of()));
        }
        if (match.status() == RouteMatchResult.Status.METHOD_NOT_ALLOWED) {
            return ResponseEntity.status(405).header(HttpHeaders.ALLOW, String.join(", ", match.allowedMethods()))
                    .body(new GatewayErrorResponse(405, "METHOD_NOT_ALLOWED", "HTTP method is not allowed for this route", List.copyOf(match.allowedMethods())));
        }
        if (principal == null) {
            return ResponseEntity.status(401).body(new GatewayErrorResponse(401, "UNAUTHENTICATED",
                    "Authentication is required", List.of()));
        }
        if (!routeAuthorization.mayAccess(principal, match.route())) {
            return ResponseEntity.status(403).body(new GatewayErrorResponse(403, "FORBIDDEN",
                    "The authenticated consumer cannot access this route", List.of()));
        }
        return forwardingService.forward(match.route(), request.getMethod(), requestPath, request.getQueryString(),
                requestHeaders(request), body);
    }

    private static HttpHeaders requestHeaders(HttpServletRequest request) {
        HttpHeaders headers = new HttpHeaders();
        Enumeration<String> names = request.getHeaderNames();
        if (names == null) return headers;
        for (String name : Collections.list(names)) {
            headers.put(name, Collections.list(request.getHeaders(name)));
        }
        return headers;
    }
}
