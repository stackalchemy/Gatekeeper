package Gatekeeper.API_management_Service.DTO.Users;

import jakarta.validation.constraints.NotNull;
public record SetManagementUserEnabledRequest(@NotNull Boolean enabled) { }
