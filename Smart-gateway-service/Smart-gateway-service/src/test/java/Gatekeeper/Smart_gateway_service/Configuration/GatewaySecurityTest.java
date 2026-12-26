package Gatekeeper.Smart_gateway_service.Configuration;

import Gatekeeper.Smart_gateway_service.Controller.HealthController;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.math.BigInteger;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewaySecurityTest {
    private static final String ISSUER = "test-issuer";
    private static final String AUDIENCE = "test-gateway-audience";
    private static final String API_AUDIENCE = "test-api-consumer-audience";

    @Test
    void healthControllerReturnsUp() {
        var response = new HealthController("Smart Gateway", "Gateway").health();
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        assertThat(response.getBody().getAppStatus()).isEqualTo("UP");
    }

    @Test
    void configuredDecoderVerifiesRealRs256TokenFromJwks() throws Exception {
        KeyPair pair = keyPair();
        try (JwksServer jwks = new JwksServer(pair)) {
            JwtDecoder decoder = configuredDecoder(jwks.uri());
            Jwt jwt = decoder.decode(token(pair, ISSUER, AUDIENCE, Instant.now().plusSeconds(120), "GATEWAY_SERVICE"));
            assertThat(jwt.getSubject()).isEqualTo("gateway-client");
            assertThat(jwt.getClaimAsString("role")).isEqualTo("GATEWAY_SERVICE");
        }
    }

    @Test
    void configuredDecoderRejectsInvalidSignature() throws Exception {
        KeyPair published = keyPair();
        KeyPair attacker = keyPair();
        try (JwksServer jwks = new JwksServer(published)) {
            JwtDecoder decoder = configuredDecoder(jwks.uri());
            assertThatThrownBy(() -> decoder.decode(token(attacker, ISSUER, AUDIENCE, Instant.now().plusSeconds(120), "GATEWAY_SERVICE")))
                    .isInstanceOf(JwtException.class);
        }
    }

    @Test
    void configuredDecoderRejectsWrongIssuerAndAudience() throws Exception {
        KeyPair pair = keyPair();
        try (JwksServer jwks = new JwksServer(pair)) {
            JwtDecoder decoder = configuredDecoder(jwks.uri());
            assertThatThrownBy(() -> decoder.decode(token(pair, "wrong-issuer", AUDIENCE, Instant.now().plusSeconds(120), "GATEWAY_SERVICE")))
                    .isInstanceOf(JwtException.class);
            assertThatThrownBy(() -> decoder.decode(token(pair, ISSUER, "wrong-audience", Instant.now().plusSeconds(120), "GATEWAY_SERVICE")))
                    .isInstanceOf(JwtException.class);
        }
    }

    @Test
    void configuredDecoderRejectsExpiredToken() throws Exception {
        KeyPair pair = keyPair();
        try (JwksServer jwks = new JwksServer(pair)) {
            JwtDecoder decoder = configuredDecoder(jwks.uri());
            assertThatThrownBy(() -> decoder.decode(token(pair, ISSUER, AUDIENCE, Instant.now().minusSeconds(60), "GATEWAY_SERVICE")))
                    .isInstanceOf(JwtException.class);
        }
    }

    @Test
    void externalConsumerContractIsAcceptedButGatewayTokenIsNotConsumerIdentity() throws Exception {
        KeyPair pair = keyPair();
        try (JwksServer jwks = new JwksServer(pair)) {
            JwtDecoder decoder = configuredDecoder(jwks.uri());
            Jwt consumer = decoder.decode(token(pair, ISSUER, API_AUDIENCE, Instant.now().plusSeconds(120), "API_CONSUMER"));
            assertThat(consumer.getClaimAsString("token_use")).isEqualTo("api_consumer");
            assertThatThrownBy(() -> decoder.decode(token(pair, ISSUER, API_AUDIENCE, Instant.now().plusSeconds(120), "GATEWAY_SERVICE")))
                    .isInstanceOf(JwtException.class);
        }
    }

    @Test
    void roleClaimMapsToSpringRoleAuthority() {
        var converter = new SecurityConfig().gatewayJwtAuthenticationConverter();
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "RS256").subject("gateway-client")
                .issuedAt(Instant.now().minusSeconds(1)).expiresAt(Instant.now().plusSeconds(60))
                .claim("role", "GATEWAY_SERVICE").build();
        var authentication = converter.convert(jwt);
        assertThat(authentication.getAuthorities()).contains(new SimpleGrantedAuthority("ROLE_GATEWAY_SERVICE"));
    }

    private JwtDecoder configuredDecoder(String jwksUri) {
        return new SecurityConfig().gatewayJwtDecoder(new GatewaySecurityProperties(ISSUER, jwksUri, AUDIENCE, API_AUDIENCE));
    }

    private static KeyPair keyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        return generator.generateKeyPair();
    }

    private static String token(KeyPair signer, String issuer, String audience, Instant expiresAt, String role) throws Exception {
        JWTClaimsSet claims = new JWTClaimsSet.Builder().issuer(issuer).subject("gateway-client")
                .audience(audience).issueTime(new Date()).expirationTime(Date.from(expiresAt))
                .claim("role", role).claim("user_id", 8L)
                .claim("token_use", "api_consumer").claim("consumer_id", 7L).claim("organization_id", 42L).build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("test-key").build(), claims);
        jwt.sign(new RSASSASigner((java.security.interfaces.RSAPrivateKey) signer.getPrivate()));
        return jwt.serialize();
    }

    private static String unsigned(BigInteger integer) {
        byte[] bytes = integer.toByteArray();
        if (bytes.length > 1 && bytes[0] == 0) bytes = java.util.Arrays.copyOfRange(bytes, 1, bytes.length);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static final class JwksServer implements AutoCloseable {
        private final HttpServer server;
        JwksServer(KeyPair pair) throws Exception {
            RSAPublicKey key = (RSAPublicKey) pair.getPublic();
            String json = "{\"keys\":[{\"kty\":\"RSA\",\"use\":\"sig\",\"alg\":\"RS256\",\"kid\":\"test-key\",\"n\":\""
                    + unsigned(key.getModulus()) + "\",\"e\":\"" + unsigned(key.getPublicExponent()) + "\"}]}";
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/jwks.json", exchange -> {
                byte[] body = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                try (var output = exchange.getResponseBody()) { output.write(body); }
            });
            server.start();
        }
        String uri() { return "http://127.0.0.1:" + server.getAddress().getPort() + "/jwks.json"; }
        @Override public void close() { server.stop(0); }
    }
}
