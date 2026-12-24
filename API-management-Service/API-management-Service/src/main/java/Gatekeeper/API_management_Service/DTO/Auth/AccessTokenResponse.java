package Gatekeeper.API_management_Service.DTO.Auth;

public record AccessTokenResponse(String accessToken, String tokenType, long expiresIn) { }
