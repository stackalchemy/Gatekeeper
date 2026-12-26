package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Configuration.ManagementServiceProperties;
import Gatekeeper.Smart_gateway_service.DTO.Management.AccessTokenResponse;
import Gatekeeper.Smart_gateway_service.DTO.Management.ApiRouteConfiguration;
import Gatekeeper.Smart_gateway_service.DTO.Management.GatewayTokenRequest;
import Gatekeeper.Smart_gateway_service.DTO.Management.ApiConsumerStatusResponse;
import Gatekeeper.Smart_gateway_service.Exception.ManagementServiceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;

@Service
public class ManagementServiceClient {
    private static final long EXPIRY_SKEW_SECONDS = 30;
    private final RestClient restClient;
    private final ManagementServiceProperties properties;
    private String accessToken;
    private Instant tokenExpiresAt = Instant.EPOCH;

    public ManagementServiceClient(RestClient.Builder builder, ManagementServiceProperties properties) {
        if (properties.baseUrl() == null || properties.baseUrl().isBlank()) {
            throw new IllegalStateException("Management Service base URL is required");
        }
        this.restClient = builder.baseUrl(properties.baseUrl()).build();
        this.properties = properties;
    }

    public List<ApiRouteConfiguration> getActiveRoutes(long organizationId) {
        if (organizationId <= 0) throw new IllegalArgumentException("Organization ID must be positive");
        String token = validToken();
        try {
            return requestRoutes(organizationId, token);
        } catch (org.springframework.web.client.HttpClientErrorException.Unauthorized expired) {
            synchronized (this) {
                if (token.equals(accessToken)) invalidateToken();
            }
            try {
                return requestRoutes(organizationId, validToken());
            } catch (org.springframework.web.client.HttpClientErrorException.Unauthorized rejected) {
                invalidateToken();
                throw new ManagementServiceException("Management Service rejected the refreshed gateway token", rejected);
            }
        }
    }

    public boolean isApiConsumerActive(long consumerId, long organizationId) {
        if (consumerId <= 0 || organizationId <= 0) throw new IllegalArgumentException("Consumer and organization IDs must be positive");
        String token = validToken();
        try {
            return requestConsumerStatus(consumerId, organizationId, token);
        } catch (org.springframework.web.client.HttpClientErrorException.Unauthorized expired) {
            synchronized (this) { if (token.equals(accessToken)) invalidateToken(); }
            try { return requestConsumerStatus(consumerId, organizationId, validToken()); }
            catch (org.springframework.web.client.HttpClientErrorException.Unauthorized rejected) {
                invalidateToken();
                throw new ManagementServiceException("Management Service rejected the refreshed gateway token", rejected);
            }
        }
    }

    private boolean requestConsumerStatus(long consumerId, long organizationId, String token) {
        try {
            ApiConsumerStatusResponse response = restClient.get()
                    .uri("/api/v1/gateway/configurations/{organizationId}/api-consumers/{consumerId}/status", organizationId, consumerId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve().body(ApiConsumerStatusResponse.class);
            if (response == null || response.consumerId() == null || response.organizationId() == null
                    || response.consumerId() != consumerId || response.organizationId() != organizationId) {
                throw new ManagementServiceException("Management Service returned an invalid consumer status response");
            }
            return response.active();
        } catch (org.springframework.web.client.HttpClientErrorException.Unauthorized expired) {
            throw expired;
        } catch (RestClientException exception) {
            throw new ManagementServiceException("Unable to verify API consumer status", exception);
        }
    }

    private List<ApiRouteConfiguration> requestRoutes(long organizationId, String token) {
        try {
            ApiRouteConfiguration[] response = restClient.get()
                    .uri("/api/v1/gateway/configurations/{organizationId}/routes", organizationId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .retrieve()
                    .body(ApiRouteConfiguration[].class);
            return response == null ? List.of() : List.copyOf(Arrays.asList(response));
        } catch (org.springframework.web.client.HttpClientErrorException.Unauthorized expired) {
            throw expired;
        } catch (RestClientException exception) {
            throw new ManagementServiceException("Unable to retrieve route configuration from Management Service", exception);
        }
    }

    private synchronized String validToken() {
        if (accessToken != null && Instant.now().isBefore(tokenExpiresAt.minusSeconds(EXPIRY_SKEW_SECONDS))) {
            return accessToken;
        }
        return acquireToken();
    }

    private String acquireToken() {
        if (properties.clientId() == null || properties.clientId().isBlank()
                || properties.clientSecret() == null || properties.clientSecret().isBlank()) {
            throw new ManagementServiceException("Gateway client credentials are not configured");
        }
        try {
            AccessTokenResponse response = restClient.post()
                    .uri("/api/v1/auth/gateway-token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new GatewayTokenRequest(properties.clientId(), properties.clientSecret()))
                    .retrieve()
                    .body(AccessTokenResponse.class);
            if (response == null || response.accessToken() == null || response.accessToken().isBlank()
                    || response.expiresIn() <= 0 || !"Bearer".equalsIgnoreCase(response.tokenType())) {
                throw new ManagementServiceException("Management Service returned an invalid gateway token response");
            }
            accessToken = response.accessToken();
            tokenExpiresAt = Instant.now().plusSeconds(response.expiresIn());
            return accessToken;
        } catch (RestClientException exception) {
            invalidateToken();
            throw new ManagementServiceException("Gateway authentication with Management Service failed", exception);
        }
    }

    private synchronized void invalidateToken() {
        accessToken = null;
        tokenExpiresAt = Instant.EPOCH;
    }
}
