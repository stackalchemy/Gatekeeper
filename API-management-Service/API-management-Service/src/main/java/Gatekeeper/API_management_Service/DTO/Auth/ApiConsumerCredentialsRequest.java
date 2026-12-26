package Gatekeeper.API_management_Service.DTO.Auth;

import jakarta.validation.constraints.NotBlank;

public record ApiConsumerCredentialsRequest(@NotBlank String clientId, @NotBlank String clientSecret) { }
