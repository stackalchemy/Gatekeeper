package Gatekeeper.Smart_gateway_service.Service;

import Gatekeeper.Smart_gateway_service.Configuration.ManagementServiceProperties;
import Gatekeeper.Smart_gateway_service.Exception.ManagementServiceException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withUnauthorizedRequest;

class ManagementServiceClientTest {
    @Test
    void acquiresGatewayTokenAndRetrievesStructuredRoutes() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://management.test/api/v1/auth/gateway-token")).andExpect(method(HttpMethod.POST))
                .andRespond(withSuccess("{\"accessToken\":\"opaque-test-token\",\"tokenType\":\"Bearer\",\"expiresIn\":300}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://management.test/api/v1/gateway/configurations/7/routes"))
                .andExpect(method(HttpMethod.GET)).andRespond(withSuccess("[{\"id\":11,\"organizationId\":7,\"routeId\":\"orders\",\"name\":\"Orders\",\"pathPattern\":\"/orders/**\",\"targetBaseUrl\":\"http://backend.test\",\"targetPathPrefix\":\"/v1\",\"requestsPerMinute\":100,\"responseTimeoutMs\":1000,\"idempotencyEnabled\":false,\"active\":true,\"configurationVersion\":2,\"allowedMethods\":[\"GET\"],\"headerRules\":[{\"executionOrder\":1,\"operation\":\"ADD\",\"headerName\":\"X-Gateway\",\"headerValue\":\"gatekeeper\"}],\"createdAt\":\"2026-01-01T00:00:00\",\"updatedAt\":\"2026-01-01T00:00:00\"}]", MediaType.APPLICATION_JSON));
        ManagementServiceClient client = new ManagementServiceClient(builder, props());

        var routes = client.getActiveRoutes(7);

        assertThat(routes).hasSize(1);
        assertThat(routes.getFirst().routeId()).isEqualTo("orders");
        assertThat(routes.getFirst().allowedMethods()).containsExactly("GET");
        assertThat(routes.getFirst().headerRules().getFirst().operation()).isEqualTo("ADD");
        server.verify();
    }

    @Test
    void reportsManagementAuthenticationFailureWithoutExposingCredentials() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://management.test/api/v1/auth/gateway-token"))
                .andRespond(withUnauthorizedRequest());
        ManagementServiceClient client = new ManagementServiceClient(builder, props());
        assertThatThrownBy(() -> client.getActiveRoutes(7)).isInstanceOf(ManagementServiceException.class)
                .hasMessage("Gateway authentication with Management Service failed");
        server.verify();
    }

    @Test
    void reportsConnectionFailure() {
        ManagementServiceClient client = new ManagementServiceClient(RestClient.builder(), props());
        assertThatThrownBy(() -> client.getActiveRoutes(7)).isInstanceOf(ManagementServiceException.class)
                .hasMessage("Gateway authentication with Management Service failed");
    }

    @Test
    void refreshesExpiredTokenAndRetriesRouteRequestOnce() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://management.test/api/v1/auth/gateway-token"))
                .andRespond(withSuccess("{\"accessToken\":\"expired-token\",\"tokenType\":\"Bearer\",\"expiresIn\":300}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://management.test/api/v1/gateway/configurations/7/routes"))
                .andRespond(withUnauthorizedRequest());
        server.expect(requestTo("http://management.test/api/v1/auth/gateway-token"))
                .andRespond(withSuccess("{\"accessToken\":\"fresh-token\",\"tokenType\":\"Bearer\",\"expiresIn\":300}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://management.test/api/v1/gateway/configurations/7/routes"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(new ManagementServiceClient(builder, props()).getActiveRoutes(7)).isEmpty();
        server.verify();
    }

    @Test
    void reacquiresTokenAfterExpiry() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        for (int i = 0; i < 2; i++) {
            server.expect(requestTo("http://management.test/api/v1/auth/gateway-token"))
                    .andRespond(withSuccess("{\"accessToken\":\"short-token-" + i + "\",\"tokenType\":\"Bearer\",\"expiresIn\":1}", MediaType.APPLICATION_JSON));
            server.expect(requestTo("http://management.test/api/v1/gateway/configurations/7/routes"))
                    .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        }
        ManagementServiceClient client = new ManagementServiceClient(builder, props());
        client.getActiveRoutes(7);
        client.getActiveRoutes(7);
        server.verify();
    }

    @Test
    void retrievesConsumerStatusWithGatewayToken() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        server.expect(requestTo("http://management.test/api/v1/auth/gateway-token"))
                .andRespond(withSuccess("{\"accessToken\":\"gateway-test-token\",\"tokenType\":\"Bearer\",\"expiresIn\":300}", MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://management.test/api/v1/gateway/configurations/7/api-consumers/11/status"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.header("Authorization", "Bearer gateway-test-token"))
                .andRespond(withSuccess("{\"consumerId\":11,\"organizationId\":7,\"active\":false}", MediaType.APPLICATION_JSON));
        assertThat(new ManagementServiceClient(builder, props()).isApiConsumerActive(11, 7)).isFalse();
        server.verify();
    }

    private ManagementServiceProperties props() {
        return new ManagementServiceProperties("http://management.test", "test-client", "test-secret-not-real");
    }
}
