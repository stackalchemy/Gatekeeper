package Gatekeeper.API_management_Service.DTO.Users;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ApiConsumerProvisionRequest(@NotBlank @Size(max = 100) String clientId) { }
