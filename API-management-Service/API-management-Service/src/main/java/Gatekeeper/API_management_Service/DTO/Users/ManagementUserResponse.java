package Gatekeeper.API_management_Service.DTO.Users;

import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import java.time.LocalDateTime;

public record ManagementUserResponse(Long id, String username, ManagementRoleCode role,
                                     Long organizationId, boolean enabled,
                                     LocalDateTime createdAt, LocalDateTime updatedAt) {
    public static ManagementUserResponse from(ManagementUser user) {
        return new ManagementUserResponse(user.getId(), user.getUsername(), user.getRole().getCode(),
                user.getOrganizationId(), user.isEnabled(), user.getCreatedAt(), user.getUpdatedAt());
    }
}
