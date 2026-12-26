package Gatekeeper.Smart_gateway_service.DTO.Management;

import java.time.LocalDateTime;
import java.util.List;

public record ApiRouteConfiguration(Long id, Long organizationId, String routeId, String name,
                                    String pathPattern, String targetBaseUrl, String targetPathPrefix,
                                    int requestsPerMinute, int responseTimeoutMs, boolean idempotencyEnabled,
                                    boolean active, int configurationVersion, List<String> allowedMethods,
                                    List<HeaderRuleConfiguration> headerRules, LocalDateTime createdAt,
                                    LocalDateTime updatedAt) { }
