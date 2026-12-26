package Gatekeeper.API_management_Service.Configuration;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.*;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.proc.SecurityContext;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.*;
import java.util.stream.Stream;

public final class JwtKeyManager {
    private final JwtProperties properties;
    private final Map<String, RSAKey> publicKeys;
    private final JWKSource<SecurityContext> source;

    public JwtKeyManager(JwtProperties properties) {
        this.properties = properties;
        requireText(properties.getActiveKeyId(), "gatekeeper.security.jwt.active-key-id");
        requireText(properties.getPrivateKeyPath(), "gatekeeper.security.jwt.private-key-path");
        requireText(properties.getPublicKeyDirectory(), "gatekeeper.security.jwt.public-key-directory");
        requireText(properties.getIssuer(), "gatekeeper.security.jwt.issuer");
        requireText(properties.getManagementAudience(), "gatekeeper.security.jwt.management-audience");
        requireText(properties.getGatewayAudience(), "gatekeeper.security.jwt.gateway-audience");
        requireText(properties.getApiConsumerAudience(), "gatekeeper.security.jwt.api-consumer-audience");
        if (Set.of(properties.getManagementAudience(), properties.getGatewayAudience(), properties.getApiConsumerAudience()).size() != 3) {
            throw new IllegalStateException("Management, gateway, and API-consumer JWT audiences must differ");
        }
        if (properties.getAccessTokenTtl() == null || properties.getAccessTokenTtl().isZero() || properties.getAccessTokenTtl().isNegative()) throw new IllegalStateException("JWT access-token TTL must be positive");
        if (!properties.getActiveKeyId().matches("[A-Za-z0-9._-]{1,64}")) throw new IllegalStateException("JWT active key id is invalid");
        try {
            Path publicDirectory=Path.of(properties.getPublicKeyDirectory()).toRealPath();
            Path privatePath=Path.of(properties.getPrivateKeyPath()).toRealPath();
            if(privatePath.startsWith(publicDirectory)) throw new IllegalStateException("JWT private key must be outside the public key directory");
            Map<String, RSAKey> loaded = loadPublicKeys(publicDirectory);
            RSAKey activePublic = loaded.get(properties.getActiveKeyId());
            if (activePublic == null) throw new IllegalStateException("The active JWT key id has no matching public key");
            RSAPrivateKey privateKey = (RSAPrivateKey) readKey(privatePath, "PRIVATE KEY", KeyType.PRIVATE);
            if (privateKey.getModulus().bitLength() < 2048 || activePublic.size() < 2048) throw new IllegalStateException("JWT RSA keys must be at least 2048 bits");
            verifyPair(activePublic.toRSAPublicKey(), privateKey);
            RSAKey activeSigner = new RSAKey.Builder(activePublic.toRSAPublicKey()).keyID(properties.getActiveKeyId())
                    .algorithm(JWSAlgorithm.RS256).keyUse(KeyUse.SIGNATURE).privateKey(privateKey).build();
            List<JWK> signingSet = new ArrayList<>();
            loaded.forEach((kid, key) -> signingSet.add(kid.equals(properties.getActiveKeyId()) ? activeSigner : key));
            this.publicKeys = Collections.unmodifiableMap(loaded);
            this.source = new ImmutableJWKSet<>(new JWKSet(signingSet));
        } catch (IOException | GeneralSecurityException | JOSEException exception) {
            throw new IllegalStateException("Unable to load external JWT key material", exception);
        }
    }

    public JwtProperties properties() { return properties; }
    public String activeKeyId() { return properties.getActiveKeyId(); }
    public JWKSource<SecurityContext> source() { return source; }
    public JWKSet publicJwkSet() { return new JWKSet(new ArrayList<>(publicKeys.values())); }

    private Map<String, RSAKey> loadPublicKeys(Path directory) throws IOException, GeneralSecurityException {
        if (!Files.isDirectory(directory)) throw new IllegalStateException("JWT public key directory does not exist");
        Map<String, RSAKey> keys = new TreeMap<>();
        try (Stream<Path> files = Files.list(directory)) {
            for (Path path : files.filter(p -> p.getFileName().toString().endsWith(".pem")).toList()) {
                String kid = path.getFileName().toString().replaceFirst("\\.pem$", "");
                if (!kid.matches("[A-Za-z0-9._-]{1,64}")) throw new IllegalStateException("JWT public key filename is not a valid key id");
                RSAPublicKey key = (RSAPublicKey) readKey(path, "PUBLIC KEY", KeyType.PUBLIC);
                if (key.getModulus().bitLength() < 2048) throw new IllegalStateException("JWT RSA keys must be at least 2048 bits");
                RSAKey jwk = new RSAKey.Builder(key).keyID(kid).algorithm(JWSAlgorithm.RS256).keyUse(KeyUse.SIGNATURE).build();
                if (keys.putIfAbsent(kid, jwk) != null) throw new IllegalStateException("Duplicate JWT key id");
            }
        }
        if (keys.isEmpty()) throw new IllegalStateException("No JWT public verification keys were found");
        return keys;
    }

    private Key readKey(Path path, String block, KeyType type) throws IOException, GeneralSecurityException {
        String pem = Files.readString(path, StandardCharsets.US_ASCII);
        String derText = pem.replace("-----BEGIN " + block + "-----", "").replace("-----END " + block + "-----", "").replaceAll("\\s", "");
        byte[] der = Base64.getDecoder().decode(derText);
        KeyFactory factory = KeyFactory.getInstance("RSA");
        return type == KeyType.PRIVATE ? factory.generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(der))
                : factory.generatePublic(new java.security.spec.X509EncodedKeySpec(der));
    }

    private void verifyPair(RSAPublicKey publicKey, RSAPrivateKey privateKey) throws GeneralSecurityException {
        byte[] challenge = "gatekeeper-rs256-key-pair-check".getBytes(StandardCharsets.US_ASCII);
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(privateKey); signature.update(challenge); byte[] signed = signature.sign();
        signature.initVerify(publicKey); signature.update(challenge);
        if (!signature.verify(signed)) throw new IllegalStateException("JWT private and active public keys do not match");
    }

    private void requireText(String value, String name) { if (value == null || value.isBlank()) throw new IllegalStateException("Required JWT property is missing: " + name); }
    private enum KeyType { PRIVATE, PUBLIC }
}
