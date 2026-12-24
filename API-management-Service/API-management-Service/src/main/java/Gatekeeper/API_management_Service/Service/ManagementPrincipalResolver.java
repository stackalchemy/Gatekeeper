package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import Gatekeeper.API_management_Service.Exception.ResourceNotFoundException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import java.util.Objects;

@Component
public class ManagementPrincipalResolver {
    private final ManagementUserService users;
    public ManagementPrincipalResolver(ManagementUserService users) { this.users = users; }

    @Transactional(readOnly = true)
    public ManagementUser resolve(Jwt jwt) {
        ManagementUser user = users.findEnabledByUsername(jwt.getSubject())
                .orElseThrow(() -> new org.springframework.security.authentication.BadCredentialsException("Management user is disabled or unavailable"));
        Object rawId = jwt.getClaim("user_id");
        Long tokenUserId = rawId instanceof Number number ? number.longValue() : null;
        Object rawOrganizationId = jwt.getClaim("organization_id");
        Long tokenOrganizationId = rawOrganizationId instanceof Number number ? number.longValue() : null;
        ManagementRoleCode tokenRole;
        try { tokenRole = ManagementRoleCode.valueOf(jwt.getClaimAsString("role")); }
        catch (RuntimeException invalidRole) { throw new org.springframework.security.authentication.BadCredentialsException("Token role is invalid"); }
        if (!Objects.equals(tokenUserId, user.getId()) || !user.hasRole(tokenRole)
                || !Objects.equals(tokenOrganizationId, user.getOrganizationId())) {
            throw new org.springframework.security.authentication.BadCredentialsException("Token no longer matches the management user");
        }
        return user;
    }
}
