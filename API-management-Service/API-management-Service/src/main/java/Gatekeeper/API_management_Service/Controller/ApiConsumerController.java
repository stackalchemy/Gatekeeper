package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.Users.ApiConsumerProvisionRequest;
import Gatekeeper.API_management_Service.DTO.Users.ApiConsumerProvisionResponse;
import Gatekeeper.API_management_Service.DTO.Users.SetManagementUserEnabledRequest;
import Gatekeeper.API_management_Service.Service.ApiConsumerService;
import Gatekeeper.API_management_Service.Service.ManagementPrincipalResolver;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/organizations/{organizationId}/api-consumers")
public class ApiConsumerController {
    private final ApiConsumerService consumers;
    private final ManagementPrincipalResolver principals;

    public ApiConsumerController(ApiConsumerService consumers, ManagementPrincipalResolver principals) {
        this.consumers = consumers;
        this.principals = principals;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public ResponseEntity<ApiConsumerProvisionResponse> provision(@AuthenticationPrincipal Jwt jwt,
            @PathVariable Long organizationId, @Valid @RequestBody ApiConsumerProvisionRequest request) {
        var provisioned = consumers.provision(principals.resolve(jwt), organizationId, request.clientId());
        var consumer = provisioned.consumer();
        var response = new ApiConsumerProvisionResponse(consumer.getId(), consumer.getOrganizationId(),
                consumer.getClientId(), provisioned.clientSecret(), consumer.isEnabled());
        return ResponseEntity.created(URI.create("/api/v1/organizations/" + organizationId
                + "/api-consumers/" + consumer.getClientId())).body(response);
    }

    @PatchMapping("/{clientId}/enabled")
    @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public ResponseEntity<Void> setEnabled(@AuthenticationPrincipal Jwt jwt, @PathVariable Long organizationId,
            @PathVariable String clientId, @Valid @RequestBody SetManagementUserEnabledRequest request) {
        consumers.setEnabled(principals.resolve(jwt), organizationId, clientId, request.enabled());
        return ResponseEntity.noContent().build();
    }
}
