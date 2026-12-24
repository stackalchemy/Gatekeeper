package Gatekeeper.API_management_Service.DTO.Routes;

import Gatekeeper.API_management_Service.Entity.RouteConfigurationVersion;
import Gatekeeper.API_management_Service.Entity.enums.RouteChangeType;
import java.time.LocalDateTime;
import java.util.Map;

public record RouteConfigurationVersionResponse(Long organizationId,String routeId,int versionNumber,
                                                RouteChangeType changeType,Map<String,Object> configuration,
                                                LocalDateTime createdAt) {
    public static RouteConfigurationVersionResponse from(RouteConfigurationVersion version) {
        return new RouteConfigurationVersionResponse(version.getOrganization().getId(),version.getRouteId(),
                version.getVersionNumber(),version.getChangeType(),version.getConfigurationSnapshot(),version.getCreatedAt());
    }
}
