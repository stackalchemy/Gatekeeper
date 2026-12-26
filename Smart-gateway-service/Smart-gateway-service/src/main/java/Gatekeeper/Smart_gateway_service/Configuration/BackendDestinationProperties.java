package Gatekeeper.Smart_gateway_service.Configuration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

@ConfigurationProperties(prefix = "gatekeeper.backend-destinations")
public record BackendDestinationProperties(List<String> allowedDestinations, boolean allowLocalAddresses) {
    public BackendDestinationProperties {
        allowedDestinations = allowedDestinations == null ? List.of() : List.copyOf(allowedDestinations);
    }
}
