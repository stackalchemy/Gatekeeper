package Gatekeeper.Smart_gateway_service.Configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "gatekeeper.consumer-status")
public record ConsumerStatusProperties(long cacheTtlMs) {
    public ConsumerStatusProperties {
        if (cacheTtlMs < 0 || cacheTtlMs > 300_000) {
            throw new IllegalArgumentException("Consumer status cache TTL must be between 0 and 300000 ms");
        }
    }
}
