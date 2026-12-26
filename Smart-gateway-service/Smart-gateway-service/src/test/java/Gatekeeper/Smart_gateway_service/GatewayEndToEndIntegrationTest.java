package Gatekeeper.Smart_gateway_service;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import Gatekeeper.Smart_gateway_service.Service.RouteRegistry;

import java.io.IOException;
import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayEndToEndIntegrationTest {
    private static final String ISSUER = "e2e-issuer";
    private static final String AUDIENCE = "e2e-gateway";
    private static final String API_AUDIENCE = "e2e-api-consumer";
    private static final TestStack STACK = TestStack.start();

    @LocalServerPort int gatewayPort;
    @Autowired RouteRegistry registry;

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("gatekeeper.management-service.base-url", STACK::managementUrl);
        registry.add("gatekeeper.management-service.client-id", () -> "local-e2e-client");
        registry.add("gatekeeper.management-service.client-secret", () -> STACK.gatewayClientSecret);
        registry.add("gatekeeper.security.jwt.issuer", () -> ISSUER);
        registry.add("gatekeeper.security.jwt.jwks-uri", STACK::jwksUrl);
        registry.add("gatekeeper.security.jwt.audience", () -> AUDIENCE);
        registry.add("gatekeeper.security.jwt.api-consumer-audience", () -> API_AUDIENCE);
        registry.add("gatekeeper.route-configuration.organization-id", () -> "42");
        registry.add("gatekeeper.route-configuration.refresh-interval-ms", () -> "3600000");
        registry.add("gatekeeper.backend-destinations.allowed-destinations", STACK::allowedBackendDestination);
        registry.add("gatekeeper.backend-destinations.allow-local-addresses", () -> "true");
        registry.add("gatekeeper.consumer-status.cache-ttl-ms", () -> "0");
    }

    @AfterAll
    static void stopStack() { STACK.close(); }

    @Test
    void gatewayAuthenticatesLoadsRoutesMatchesAndForwardsGet() throws Exception {
        awaitRouteLoad();
        int backendCount = STACK.backendRequests.get();
        HttpResponse<String> response = send("GET", "/e2e/orders?origin=test", null);
        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).isEqualTo("backend GET /upstream/e2e/orders?origin=test");
        assertThat(response.headers().firstValue("X-E2E-Backend")).contains("local");
        assertThat(STACK.tokenRequests.get()).isGreaterThan(0);
        assertThat(STACK.routeRequests.get()).isGreaterThan(0);
        assertThat(STACK.backendRequests.get()).isEqualTo(backendCount + 1);
    }

    @Test
    void gatewayForwardsAuthenticatedPostBodyEndToEnd() throws Exception {
        awaitRouteLoad();
        int backendCount = STACK.backendRequests.get();
        HttpResponse<String> response = send("POST", "/e2e/orders?mode=submit", "order-body");
        assertThat(response.statusCode()).isEqualTo(202);
        assertThat(response.body()).isEqualTo("backend POST /upstream/e2e/orders?mode=submit order-body");
        assertThat(STACK.backendRequests.get()).isEqualTo(backendCount + 1);
    }

    @Test
    void optionsAndHeadAreAcceptedAndForwarded() throws Exception {
        awaitRouteLoad();
        int backendCount = STACK.backendRequests.get();
        HttpResponse<String> options = send("OPTIONS", "/e2e/orders", null);
        HttpResponse<String> head = send("HEAD", "/e2e/orders", null);
        assertThat(options.statusCode()).isEqualTo(202);
        assertThat(head.statusCode()).isEqualTo(202);
        assertThat(head.body()).isEmpty();
        assertThat(STACK.backendRequests.get()).isEqualTo(backendCount + 2);
    }

    @Test
    void gatewayServiceAndCrossOrganizationConsumersCannotCallMatchedRoute() throws Exception {
        awaitRouteLoad();
        int backendCount = STACK.backendRequests.get();
        assertThat(send("GET", "/e2e/orders", null, signedToken("GATEWAY_SERVICE", AUDIENCE, 42L)).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/e2e/orders", null, signedToken("API_CONSUMER", API_AUDIENCE, 99L)).statusCode()).isEqualTo(403);
        assertThat(send("GET", "/e2e/orders", null, null).statusCode()).isEqualTo(401);
        assertThat(STACK.backendRequests.get()).isEqualTo(backendCount);
    }

    @Test
    void disabledConsumerCannotReuseAlreadyIssuedToken() throws Exception {
        awaitRouteLoad();
        String alreadyIssued = consumerToken();
        assertThat(send("GET", "/e2e/orders", null, alreadyIssued).statusCode()).isEqualTo(202);
        STACK.consumerActive.set(false);
        try {
            assertThat(send("GET", "/e2e/orders", null, alreadyIssued).statusCode()).isEqualTo(403);
        } finally { STACK.consumerActive.set(true); }
    }

    private void awaitRouteLoad() {
        long deadline = System.nanoTime() + java.time.Duration.ofSeconds(5).toNanos();
        while (registry.findByRouteId("e2e-orders").isEmpty() && System.nanoTime() < deadline) {
            try { Thread.sleep(10); } catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
        }
        assertThat(registry.findByRouteId("e2e-orders")).isPresent();
    }

    private HttpResponse<String> send(String method, String path, String body) throws Exception {
        return send(method, path, body, consumerToken());
    }

    private HttpResponse<String> send(String method, String path, String body, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + gatewayPort + path))
                .timeout(java.time.Duration.ofSeconds(5))
                .header("Content-Type", "text/plain");
        if (token != null) request.header("Authorization", "Bearer " + token);
        HttpRequest.BodyPublisher publisher = body == null ? HttpRequest.BodyPublishers.noBody()
                : HttpRequest.BodyPublishers.ofString(body);
        return HttpClient.newHttpClient().send(request.method(method, publisher).build(), HttpResponse.BodyHandlers.ofString());
    }

    private static String consumerToken() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(URI.create(STACK.managementUrl() + "/api/v1/auth/api-client-token"))
                .timeout(java.time.Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString("{\"clientId\":\"local-e2e-consumer\",\"clientSecret\":\"" + STACK.apiConsumerSecret + "\"}"))
                .build();
        HttpResponse<String> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("\\\"accessToken\\\":\\\"([^\\\"]+)\\\"").matcher(response.body());
        assertThat(matcher.find()).isTrue();
        return matcher.group(1);
    }

    private static String signedConsumerToken(TestStack stack) throws Exception {
        return signedToken(stack, "API_CONSUMER", API_AUDIENCE, 42L);
    }

    private static String signedToken(String role, String audience, long organizationId) throws Exception {
        return signedToken(STACK, role, audience, organizationId);
    }

    private static String signedToken(TestStack stack, String role, String audience, long organizationId) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(ISSUER).subject("local-e2e-consumer")
                .audience(audience).issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(300)))
                .claim("role", role).claim("token_use", "api_consumer")
                .claim("consumer_id", 7L).claim("organization_id", organizationId).jwtID("e2e-token").build();
        SignedJWT token = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("e2e-key").build(), claims);
        token.sign(new RSASSASigner(stack.keyPair.getPrivate()));
        return token.serialize();
    }

    private static final class TestStack implements AutoCloseable {
        final KeyPair keyPair;
        final HttpServer management;
        final HttpServer backend;
        final ExecutorService executor = Executors.newCachedThreadPool();
        final AtomicInteger tokenRequests = new AtomicInteger();
        final AtomicInteger consumerTokenRequests = new AtomicInteger();
        final AtomicInteger routeRequests = new AtomicInteger();
        final AtomicInteger backendRequests = new AtomicInteger();
        final AtomicBoolean consumerActive = new AtomicBoolean(true);
        final String gatewayClientSecret = randomSecret();
        final String apiConsumerSecret = randomSecret();
        final String gatewayAccessToken = randomSecret();

        private TestStack(KeyPair keyPair, HttpServer management, HttpServer backend) {
            this.keyPair = keyPair; this.management = management; this.backend = backend;
        }

        static TestStack start() {
            try {
                KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
                generator.initialize(2048);
                KeyPair pair = generator.generateKeyPair();
                HttpServer management = server();
                HttpServer backend = server();
                TestStack stack = new TestStack(pair, management, backend);
                management.setExecutor(stack.executor);
                backend.setExecutor(stack.executor);
                stack.registerManagement();
                stack.registerBackend();
                management.start(); backend.start();
                return stack;
            } catch (Exception exception) { throw new ExceptionInInitializerError(exception); }
        }

        private static HttpServer server() throws IOException { return HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0); }
        String managementUrl() { return "http://127.0.0.1:" + management.getAddress().getPort(); }
        String jwksUrl() { return managementUrl() + "/api/v1/auth/jwks.json"; }

        private void registerManagement() {
            management.createContext("/api/v1/auth/gateway-token", exchange -> {
                tokenRequests.incrementAndGet();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                int status = body.contains("local-e2e-client") && body.contains(gatewayClientSecret) ? 200 : 401;
                respond(exchange, status, "application/json", "{\"accessToken\":\"" + gatewayAccessToken + "\",\"tokenType\":\"Bearer\",\"expiresIn\":300}");
            });
            management.createContext("/api/v1/auth/api-client-token", exchange -> {
                consumerTokenRequests.incrementAndGet();
                String request = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                if (!request.contains("local-e2e-consumer") || !request.contains(apiConsumerSecret)) {
                    respond(exchange, 401, "application/json", "{}"); return;
                }
                try {
                    respond(exchange, 200, "application/json", "{\"accessToken\":\"" + signedConsumerToken(this) + "\",\"tokenType\":\"Bearer\",\"expiresIn\":300}");
                } catch (Exception failure) { respond(exchange, 500, "application/json", "{}"); }
            });
            management.createContext("/api/v1/gateway/configurations/42/routes", exchange -> {
                routeRequests.incrementAndGet();
                if (!("Bearer " + gatewayAccessToken).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    respond(exchange, 401, "application/json", "{}"); return;
                }
                String routes = "[{\"id\":42,\"organizationId\":42,\"routeId\":\"e2e-orders\",\"name\":\"E2E orders\","
                        + "\"pathPattern\":\"/e2e/orders\",\"targetBaseUrl\":\"" + backendUrl() + "\",\"targetPathPrefix\":\"/upstream\","
                        + "\"requestsPerMinute\":60,\"responseTimeoutMs\":2000,\"idempotencyEnabled\":false,\"active\":true,"
                        + "\"configurationVersion\":1,\"allowedMethods\":[\"GET\",\"POST\",\"OPTIONS\",\"HEAD\"],\"headerRules\":[],\"createdAt\":null,\"updatedAt\":null}]";
                respond(exchange, 200, "application/json", routes);
            });
            management.createContext("/api/v1/gateway/configurations/42/api-consumers/7/status", exchange -> {
                if (!("Bearer " + gatewayAccessToken).equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                    respond(exchange, 401, "application/json", "{}"); return;
                }
                respond(exchange, 200, "application/json", "{\"consumerId\":7,\"organizationId\":42,\"active\":" + consumerActive.get() + "}");
            });
            management.createContext("/api/v1/auth/jwks.json", exchange -> {
                RSAPublicKey publicKey = (RSAPublicKey) keyPair.getPublic();
                String jwks = "{\"keys\":[{\"kty\":\"RSA\",\"use\":\"sig\",\"alg\":\"RS256\",\"kid\":\"e2e-key\",\"n\":\""
                        + unsigned(publicKey.getModulus()) + "\",\"e\":\"" + unsigned(publicKey.getPublicExponent()) + "\"}]}";
                respond(exchange, 200, "application/json", jwks);
            });
        }

        private void registerBackend() {
            backend.createContext("/", exchange -> {
                backendRequests.incrementAndGet();
                String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
                String text = "backend " + exchange.getRequestMethod() + " " + exchange.getRequestURI()
                        + (body.isEmpty() ? "" : " " + body);
                exchange.getResponseHeaders().add("X-E2E-Backend", "local");
                respond(exchange, 202, "text/plain", text);
            });
        }

        private String backendUrl() { return "http://127.0.0.1:" + backend.getAddress().getPort(); }
        String allowedBackendDestination() { return "127.0.0.1:" + backend.getAddress().getPort(); }
        private static String randomSecret() {
            byte[] bytes = new byte[32];
            new java.security.SecureRandom().nextBytes(bytes);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }

        private static void respond(HttpExchange exchange, int status, String contentType, String body) throws IOException {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(status, bytes.length);
            try (var output = exchange.getResponseBody()) { output.write(bytes); }
        }

        private static String unsigned(BigInteger integer) {
            byte[] bytes = integer.toByteArray();
            if (bytes.length > 1 && bytes[0] == 0) bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        }

        @Override public void close() { management.stop(0); backend.stop(0); executor.shutdownNow(); }
    }
}
