package Gatekeeper.API_management_Service.DTO.Users;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.AssertTrue;

public record ManagementUserProvisionRequest(
        @NotBlank @Size(max = 100) String username,
        @NotBlank @Size(min = 12, max = 72) String password) {
    @AssertTrue(message="Password exceeds BCrypt's 72-byte input limit")
    public boolean isPasswordWithinBcryptLimit() { return password == null || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72; }
}
