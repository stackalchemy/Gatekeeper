package Gatekeeper.API_management_Service.DTO.Organizations;

import Gatekeeper.API_management_Service.Entity.Organization;
import Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus;
import java.time.LocalDateTime;

public record OrganizationResponse(Long id, String name, String slug, OrganizationStatus status,
                                   LocalDateTime createdAt, LocalDateTime updatedAt, LocalDateTime deletedAt) {
    public static OrganizationResponse from(Organization organization) {
        return new OrganizationResponse(organization.getId(), organization.getName(), organization.getSlug(),
                organization.getStatus(), organization.getCreatedAt(), organization.getUpdatedAt(), organization.getDeletedAt());
    }
}
