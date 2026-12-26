package Gatekeeper.Smart_gateway_service.Configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gatekeeper.route-configuration")
public record RouteConfigurationProperties(Long organizationId, long refreshIntervalMs) { }
