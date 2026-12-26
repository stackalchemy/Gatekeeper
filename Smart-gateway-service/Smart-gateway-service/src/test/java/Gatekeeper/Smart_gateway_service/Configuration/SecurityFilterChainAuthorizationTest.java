package Gatekeeper.Smart_gateway_service.Configuration;

import Gatekeeper.Smart_gateway_service.Controller.HealthController;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.mock.web.MockServletContext;

import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;

import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.webAppContextSetup;

class SecurityFilterChainAuthorizationTest {
    private AnnotationConfigWebApplicationContext context;
    private MockMvc mvc;
    private HttpServer jwksServer;
    private RSAPrivateKey privateKey;

    @BeforeEach
    void setUp() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            privateKey = (RSAPrivateKey) pair.getPrivate();
            jwksServer = startJwksServer(pair);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
        context = new AnnotationConfigWebApplicationContext();
        context.setServletContext(new MockServletContext());
        context.register(TestSecurityConfiguration.class);
        TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context,
                "gatekeeper.security.jwt.issuer=test-issuer",
                "gatekeeper.security.jwt.jwks-uri=http://127.0.0.1:" + jwksServer.getAddress().getPort() + "/jwks.json",
                "gatekeeper.security.jwt.audience=test-audience",
                "gatekeeper.security.jwt.api-consumer-audience=test-api-consumer-audience",
                "gatekeeper.management-service.base-url=http://localhost:8082",
                "gatekeeper.management-service.client-id=test-client",
                "gatekeeper.management-service.client-secret=test-secret");
        context.refresh();
        mvc = webAppContextSetup(context).apply(springSecurity()).build();
    }

    @AfterEach
    void tearDown() {
        if (context != null) context.close();
        if (jwksServer != null) jwksServer.stop(0);
    }

    @Test
    void healthIsPublic() throws Exception {
        mvc.perform(get("/health")).andExpect(status().isOk());
    }

    @Test
    void gatewayConfigurationRequiresGatewayServiceRole() throws Exception {
        mvc.perform(get("/api/v1/gateway/configurations/2/routes")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/gateway/configurations/2/routes").header("Authorization", "Bearer " + token("GATEWAY_SERVICE")))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/gateway/configurations/2/routes").header("Authorization", "Bearer " + token("API_CONSUMER")))
                .andExpect(status().isForbidden());
    }

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    @Import(SecurityConfig.class)
    static class TestSecurityConfiguration {
        @Bean HealthController healthController() { return new HealthController("Smart Gateway", "Gateway"); }
    }

    private String token(String role) throws Exception {
        boolean consumer = "API_CONSUMER".equals(role);
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer("test-issuer").subject("gateway-client")
                .audience(consumer ? "test-api-consumer-audience" : "test-audience")
                .issueTime(new Date()).expirationTime(Date.from(Instant.now().plusSeconds(120)))
                .claim("role", role).claim("user_id", 8L)
                .claim("token_use", "api_consumer").claim("consumer_id", 8L).claim("organization_id", 42L).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("security-test-key").build(), claims);
        jwt.sign(new RSASSASigner(privateKey));
        return jwt.serialize();
    }

    private static HttpServer startJwksServer(KeyPair pair) throws Exception {
        RSAPublicKey key = (RSAPublicKey) pair.getPublic();
        String jwks = "{\"keys\":[{\"kty\":\"RSA\",\"use\":\"sig\",\"alg\":\"RS256\",\"kid\":\"security-test-key\",\"n\":\""
                + unsigned(key.getModulus()) + "\",\"e\":\"" + unsigned(key.getPublicExponent()) + "\"}]}";
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/jwks.json", exchange -> {
            byte[] body = jwks.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        return server;
    }

    private static String unsigned(BigInteger integer) {
        byte[] bytes = integer.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
