package Gatekeeper.Smart_gateway_service.Configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gatekeeper.security.jwt")
public record GatewaySecurityProperties(String issuer, String jwksUri, String audience, String apiConsumerAudience) { }
