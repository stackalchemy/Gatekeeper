package Gatekeeper.API_management_Service.DTO.Routes;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

public record RouteWriteRequest(
        @NotBlank @Size(max = 100) String routeId,
        @NotBlank @Size(max = 150) String name,
        @NotBlank @Size(max = 255) String pathPattern,
        @NotBlank @Size(max = 512) String targetBaseUrl,
        @Size(max = 255) String targetPathPrefix,
        @Positive int requestsPerMinute,
        @Positive int responseTimeoutMs,
        boolean idempotencyEnabled,
        @NotEmpty List<@NotBlank @Size(max = 16) String> allowedMethods,
        List<@Valid HeaderRuleRequest> headerRules) { }
