package Gatekeeper.API_management_Service.Controller;

import Gatekeeper.API_management_Service.DTO.Organizations.*;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Service.ManagementPrincipalResolver;
import Gatekeeper.API_management_Service.Service.OrganizationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.List;

@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {
    private final OrganizationService organizations;
    private final ManagementPrincipalResolver principals;
    public OrganizationController(OrganizationService organizations, ManagementPrincipalResolver principals) { this.organizations=organizations; this.principals=principals; }

    @PostMapping @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public ResponseEntity<OrganizationResponse> create(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody OrganizationCreateRequest request) {
        ManagementUser actor=principals.resolve(jwt);
        OrganizationResponse created=OrganizationResponse.from(organizations.create(actor,request.name(),request.slug()));
        return ResponseEntity.created(URI.create("/api/v1/organizations/"+created.id())).body(created);
    }

    @GetMapping @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public List<OrganizationResponse> list(@AuthenticationPrincipal Jwt jwt) {
        return organizations.findAll(principals.resolve(jwt)).stream().map(OrganizationResponse::from).toList();
    }

    @GetMapping("/{organizationId}") @PreAuthorize("hasAnyRole('PLATFORM_ADMIN','TENANT_ADMIN')")
    public OrganizationResponse get(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId) {
        ManagementUser actor=principals.resolve(jwt);
        return organizations.findById(actor,organizationId).map(OrganizationResponse::from)
                .orElseThrow(()->new Gatekeeper.API_management_Service.Exception.ResourceNotFoundException("Organization does not exist"));
    }

    @PostMapping("/{organizationId}/activate") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public OrganizationResponse activate(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId) { return OrganizationResponse.from(organizations.activate(principals.resolve(jwt),organizationId)); }
    @PostMapping("/{organizationId}/suspend") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public OrganizationResponse suspend(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId) { return OrganizationResponse.from(organizations.suspend(principals.resolve(jwt),organizationId)); }
    @DeleteMapping("/{organizationId}") @PreAuthorize("hasRole('PLATFORM_ADMIN')")
    public OrganizationResponse softDelete(@AuthenticationPrincipal Jwt jwt,@PathVariable Long organizationId) { return OrganizationResponse.from(organizations.softDelete(principals.resolve(jwt),organizationId)); }
}
