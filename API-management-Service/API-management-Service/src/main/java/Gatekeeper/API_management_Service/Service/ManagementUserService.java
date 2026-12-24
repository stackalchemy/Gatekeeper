package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Entity.ManagementRole;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.Organization;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import Gatekeeper.API_management_Service.Exception.ResourceNotFoundException;
import Gatekeeper.API_management_Service.Repository.ManagementRoleRepository;
import Gatekeeper.API_management_Service.Repository.ManagementUserRepository;
import Gatekeeper.API_management_Service.Repository.OrganizationRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

@Service
@Transactional(readOnly = true)
public class ManagementUserService {

    private final ManagementUserRepository users;
    private final ManagementRoleRepository roles;
    private final OrganizationRepository organizations;
    private final ControlPlaneAuditService auditService;

    public ManagementUserService(ManagementUserRepository users,
                                 ManagementRoleRepository roles,
                                 OrganizationRepository organizations,
                                 ControlPlaneAuditService auditService) {
        this.users = users;
        this.roles = roles;
        this.organizations = organizations;
        this.auditService = auditService;
    }

    @Transactional
    public ManagementUser provisionTenantAdmin(ManagementUser actor, Long organizationId,
                                                String username, String passwordHash) {
        requirePlatformAdmin(actor);
        Organization organization = organizations.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization does not exist"));
        if (organization.getStatus() == Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus.DELETED) {
            throw new IllegalStateException("A deleted organization cannot receive a tenant administrator");
        }
        if (users.existsByOrganization_IdAndRole_Code(organizationId, ManagementRoleCode.TENANT_ADMIN)) {
            throw new IllegalArgumentException("Organization already has a tenant administrator");
        }
        ManagementUser created = save(organization, ManagementRoleCode.TENANT_ADMIN, username, passwordHash);
        auditService.recordSuccess(organization, actor.getUsername(), "CREATE_MANAGEMENT_USER",
                "MANAGEMENT_USER", username, null, 0L, null);
        return created;
    }

    @Transactional
    public ManagementUser provisionPlatformAdmin(ManagementUser actor, String username, String passwordHash) {
        requirePlatformAdmin(actor);
        ManagementUser created = save(null, ManagementRoleCode.PLATFORM_ADMIN, username, passwordHash);
        auditService.recordSuccess(null, actor.getUsername(), "CREATE_MANAGEMENT_USER",
                "MANAGEMENT_USER", username, null, 0L, null);
        return created;
    }

    @Transactional
    public ManagementUser provisionGatewayService(ManagementUser actor, String username, String credentialHash) {
        requirePlatformAdmin(actor);
        ManagementUser created = save(null, ManagementRoleCode.GATEWAY_SERVICE, username, credentialHash);
        auditService.recordSuccess(null, actor.getUsername(), "CREATE_MANAGEMENT_USER",
                "MANAGEMENT_USER", username, null, 0L, null);
        return created;
    }

    @Transactional
    public void setEnabled(ManagementUser actor, Long userId, boolean enabled) {
        requirePlatformAdmin(actor);
        ManagementUser target = users.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Management user does not exist"));
        if (target.hasRole(ManagementRoleCode.PLATFORM_ADMIN) && target.getId().equals(actor.getId()) && !enabled) {
            throw new IllegalArgumentException("A platform administrator cannot disable its own account");
        }
        if (enabled) target.enable(); else target.disable();
        auditService.recordSuccess(target.getOrganization(), actor.getUsername(),
                enabled ? "ENABLE_MANAGEMENT_USER" : "DISABLE_MANAGEMENT_USER",
                "MANAGEMENT_USER", target.getUsername(), null, 0L, null);
    }

    public Optional<ManagementUser> findEnabledByUsername(String username) {
        return users.findByUsernameAndEnabledTrue(username);
    }

    public ManagementUser findByIdForPlatformAdmin(ManagementUser actor, Long userId) {
        requirePlatformAdmin(actor);
        ManagementUser user=users.findById(userId).orElseThrow(() -> new ResourceNotFoundException("Management user does not exist"));
        user.getRole().getCode();
        return user;
    }

    private ManagementUser save(Organization organization, ManagementRoleCode code,
                                String username, String passwordHash) {
        if (username == null || username.isBlank() || username.length() > 100) {
            throw new IllegalArgumentException("Username must contain 1 to 100 characters");
        }
        if (passwordHash == null || passwordHash.isBlank() || passwordHash.length() > 255) {
            throw new IllegalArgumentException("A pre-hashed credential is required");
        }
        if (users.existsByUsername(username)) {
            throw new IllegalArgumentException("A management user with this username already exists");
        }
        ManagementRole role = roles.findByCode(code)
                .orElseThrow(() -> new IllegalStateException("Required management role is not initialized: " + code));
        try { return users.saveAndFlush(new ManagementUser(organization, role, username, passwordHash)); }
        catch (DataIntegrityViolationException exception) {
            String constraint = constraintName(exception);
            if (constraint != null && constraint.toLowerCase(java.util.Locale.ROOT).contains("uk_management_users_username")) throw new IllegalArgumentException("A management user with this username already exists", exception);
            if (constraint != null && constraint.toLowerCase(java.util.Locale.ROOT).contains("uk_management_users_organization")) throw new IllegalArgumentException("Organization already has a tenant administrator", exception);
            throw exception;
        }
    }

    private void requirePlatformAdmin(ManagementUser actor) {
        if (actor == null || !actor.isEnabled() || !actor.hasRole(ManagementRoleCode.PLATFORM_ADMIN)) {
            throw new SecurityException("An enabled platform administrator is required");
        }
    }

    private String constraintName(Throwable exception) { for (Throwable cause=exception;cause!=null;cause=cause.getCause()) if(cause instanceof ConstraintViolationException violation) return violation.getConstraintName(); return null; }
}
