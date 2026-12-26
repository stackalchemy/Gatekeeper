package Gatekeeper.Smart_gateway_service.DTO.Management;

public record AccessTokenResponse(String accessToken, String tokenType, long expiresIn) { }
