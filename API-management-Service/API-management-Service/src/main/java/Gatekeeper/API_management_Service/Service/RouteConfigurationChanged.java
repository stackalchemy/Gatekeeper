package Gatekeeper.API_management_Service.Service;
public record RouteConfigurationChanged(Long organizationId,String routeId,int version,String changeType) {}
