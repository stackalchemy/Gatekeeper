package Gatekeeper.API_management_Service;

import org.springframework.test.context.DynamicPropertyRegistry;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;

final class TestJwtKeys {
    private static final Path DIRECTORY;
    private static final Path PRIVATE_KEY;
    private static RSAPublicKey PUBLIC_KEY;
    static {
        try {
            KeyPairGenerator generator=KeyPairGenerator.getInstance("RSA");generator.initialize(2048);KeyPair pair=generator.generateKeyPair();
            PUBLIC_KEY=(RSAPublicKey)pair.getPublic();
            Path root=Files.createTempDirectory("gatekeeper-test-jwt-"); DIRECTORY=Files.createDirectory(root.resolve("public"));
            PRIVATE_KEY=root.resolve("private.pem");
            Files.writeString(DIRECTORY.resolve("test-kid.pem"),pem("PUBLIC KEY",pair.getPublic().getEncoded()));
            Files.writeString(PRIVATE_KEY,pem("PRIVATE KEY",pair.getPrivate().getEncoded()));
            root.toFile().deleteOnExit(); DIRECTORY.toFile().deleteOnExit(); DIRECTORY.resolve("test-kid.pem").toFile().deleteOnExit(); PRIVATE_KEY.toFile().deleteOnExit();
        } catch(Exception exception) { throw new ExceptionInInitializerError(exception); }
    }

    static void register(DynamicPropertyRegistry registry) {
        registry.add("gatekeeper.security.jwt.active-key-id",()->"test-kid");
        registry.add("gatekeeper.security.jwt.private-key-path",PRIVATE_KEY::toString);
        registry.add("gatekeeper.security.jwt.public-key-directory",DIRECTORY::toString);
        registry.add("gatekeeper.security.jwt.issuer",()->"gatekeeper-test-issuer");
        registry.add("gatekeeper.security.jwt.management-audience",()->"gatekeeper-test-management");
        registry.add("gatekeeper.security.jwt.gateway-audience",()->"gatekeeper-test-gateway");
        registry.add("gatekeeper.security.jwt.api-consumer-audience",()->"gatekeeper-test-api-consumer");
    }

    static RSAPublicKey publicKey() { return PUBLIC_KEY; }

    private static String pem(String label,byte[] bytes) {
        String encoded=Base64.getMimeEncoder(64,new byte[]{'\n'}).encodeToString(bytes);
        return "-----BEGIN "+label+"-----\n"+encoded+"\n-----END "+label+"-----\n";
    }
    private TestJwtKeys() { }
}
