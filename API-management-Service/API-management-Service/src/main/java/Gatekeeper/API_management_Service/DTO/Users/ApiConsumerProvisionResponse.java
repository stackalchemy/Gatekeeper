package Gatekeeper.API_management_Service.DTO.Users;

public record ApiConsumerProvisionResponse(Long id, Long organizationId, String clientId,
                                           String clientSecret, boolean enabled) { }
