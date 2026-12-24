package Gatekeeper.API_management_Service.Configuration;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.jwk.source.JWKSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.*;
import org.springframework.security.oauth2.jwt.*;
import java.util.Set;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtSecurityConfiguration {
    @Bean JwtKeyManager jwtKeyManager(JwtProperties properties) { return new JwtKeyManager(properties); }
    @Bean JWKSource<SecurityContext> jwkSource(JwtKeyManager keys) { return keys.source(); }
    @Bean JwtEncoder jwtEncoder(JWKSource<SecurityContext> source) { return new NimbusJwtEncoder(source); }

    @Bean JwtDecoder jwtDecoder(JWKSource<SecurityContext> source, JwtProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSource(source)
                .jwsAlgorithm(org.springframework.security.oauth2.jose.jws.SignatureAlgorithm.RS256).build();
        OAuth2TokenValidator<Jwt> issuerValidator = JwtValidators.createDefaultWithIssuer(properties.getIssuer());
        OAuth2TokenValidator<Jwt> audienceValidator = jwt -> {
            boolean valid = jwt.getAudience().contains(properties.getManagementAudience())
                    || jwt.getAudience().contains(properties.getGatewayAudience());
            return valid ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Required audience is missing", null));
        };
        OAuth2TokenValidator<Jwt> roleValidator = jwt -> {
            String role = jwt.getClaimAsString("role");
            return role != null && Set.of("PLATFORM_ADMIN", "TENANT_ADMIN", "GATEWAY_SERVICE").contains(role)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Role claim is invalid", null));
        };
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(issuerValidator, audienceValidator, roleValidator));
        return decoder;
    }
}
