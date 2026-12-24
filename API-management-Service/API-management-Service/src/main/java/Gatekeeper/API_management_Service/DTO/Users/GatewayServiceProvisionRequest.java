package Gatekeeper.API_management_Service.DTO.Users;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.AssertTrue;

public record GatewayServiceProvisionRequest(
        @NotBlank @Size(max = 100) String clientId,
        @NotBlank @Size(min = 32, max = 72) String clientSecret) {
    @AssertTrue(message="Client secret exceeds BCrypt's 72-byte input limit")
    public boolean isSecretWithinBcryptLimit() { return clientSecret == null || clientSecret.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72; }
}
