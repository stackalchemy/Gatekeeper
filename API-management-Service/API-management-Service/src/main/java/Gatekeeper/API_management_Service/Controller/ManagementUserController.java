package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.Users.*;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Service.ManagementPrincipalResolver;
import Gatekeeper.API_management_Service.Service.ManagementUserService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.net.URI;

@RestController
@RequestMapping("/api/v1/management-users")
public class ManagementUserController {
    private final ManagementUserService users; private final ManagementPrincipalResolver principals; private final PasswordEncoder encoder;
    public ManagementUserController(ManagementUserService users,ManagementPrincipalResolver principals,PasswordEncoder encoder){this.users=users;this.principals=principals;this.encoder=encoder;}

    @PostMapping("/platform-admins") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<ManagementUserResponse> provisionPlatformAdmin(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody ManagementUserProvisionRequest request){ManagementUser user=users.provisionPlatformAdmin(principals.resolve(jwt),request.username(),encoder.encode(request.password()));ManagementUserResponse response=ManagementUserResponse.from(user);return ResponseEntity.created(URI.create("/api/v1/management-users/"+response.id())).body(response);}

    @PostMapping("/gateway-services") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<ManagementUserResponse> provisionGatewayService(@AuthenticationPrincipal Jwt jwt,@Valid @RequestBody GatewayServiceProvisionRequest request){ManagementUser user=users.provisionGatewayService(principals.resolve(jwt),request.clientId(),encoder.encode(request.clientSecret()));ManagementUserResponse response=ManagementUserResponse.from(user);return ResponseEntity.created(URI.create("/api/v1/management-users/"+response.id())).body(response);}

    @PostMapping("/organizations/{organizationId}/tenant-admins") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<ManagementUserResponse> provisionTenantAdmin(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId,@Valid @RequestBody ManagementUserProvisionRequest request){ManagementUser user=users.provisionTenantAdmin(principals.resolve(jwt),organizationId,request.username(),encoder.encode(request.password()));ManagementUserResponse response=ManagementUserResponse.from(user);return ResponseEntity.created(URI.create("/api/v1/management-users/"+response.id())).body(response);}

    @GetMapping("/{userId}") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ManagementUserResponse get(@AuthenticationPrincipal Jwt jwt,@PathVariable Long userId){return ManagementUserResponse.from(users.findByIdForPlatformAdmin(principals.resolve(jwt),userId));}

    @PatchMapping("/{userId}/enabled") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<Void> setEnabled(@AuthenticationPrincipal Jwt jwt,@PathVariable Long userId,@Valid @RequestBody SetManagementUserEnabledRequest request){users.setEnabled(principals.resolve(jwt),userId,request.enabled());return ResponseEntity.noContent().build();}
}
