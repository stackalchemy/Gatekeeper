package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.Configuration.JwtKeyManager;
import Gatekeeper.API_management_Service.DTO.Auth.*;
import Gatekeeper.API_management_Service.Service.ManagementAuthenticationService;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthenticationController {
    private final ManagementAuthenticationService authentication;
    private final JwtKeyManager keys;
    public AuthenticationController(ManagementAuthenticationService authentication, JwtKeyManager keys) {
        this.authentication = authentication; this.keys = keys;
    }

    @PostMapping("/login")
    public ResponseEntity<AccessTokenResponse> login(@Valid @RequestBody ManagementLoginRequest request) {
        return ResponseEntity.ok(authentication.login(request.username(), request.password()));
    }

    @PostMapping("/gateway-token")
    public ResponseEntity<AccessTokenResponse> gatewayToken(@Valid @RequestBody GatewayClientCredentialsRequest request) {
        return ResponseEntity.ok(authentication.gatewayToken(request.clientId(), request.clientSecret()));
    }

    @PostMapping("/api-client-token")
    public ResponseEntity<AccessTokenResponse> apiConsumerToken(@Valid @RequestBody ApiConsumerCredentialsRequest request) {
        return ResponseEntity.ok(authentication.apiConsumerToken(request.clientId(), request.clientSecret()));
    }

    @GetMapping(value = "/jwks.json", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Object>> jwks() {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(java.time.Duration.ofSeconds(60)).cachePublic())
                .body(keys.publicJwkSet().toJSONObject());
    }
}
