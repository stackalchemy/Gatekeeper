package Gatekeeper.Smart_gateway_service.Configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gatekeeper.management-service")
public record ManagementServiceProperties(String baseUrl, String clientId, String clientSecret) { }
