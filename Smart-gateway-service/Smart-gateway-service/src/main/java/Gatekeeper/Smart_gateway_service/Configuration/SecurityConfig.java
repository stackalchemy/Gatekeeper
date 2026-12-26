package Gatekeeper.Smart_gateway_service.Configuration;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.authentication.AbstractAuthenticationToken;

import java.util.List;

@Configuration
@EnableConfigurationProperties({GatewaySecurityProperties.class, ManagementServiceProperties.class, BackendDestinationProperties.class})
public class SecurityConfig {
    @Bean
    OAuth2TokenValidator<Jwt> gatewayJwtValidator(GatewaySecurityProperties properties) {
        if (properties.issuer() == null || properties.issuer().isBlank() || properties.audience() == null
                || properties.audience().isBlank() || properties.apiConsumerAudience() == null
                || properties.apiConsumerAudience().isBlank() || properties.audience().equals(properties.apiConsumerAudience())) {
            throw new IllegalStateException("Gateway and API-consumer JWT configuration must be present and use distinct audiences");
        }
        OAuth2TokenValidator<Jwt> issuer = JwtValidators.createDefaultWithIssuer(properties.issuer());
        OAuth2TokenValidator<Jwt> tokenContract = jwt -> {
            String role = jwt.getClaimAsString("role");
            boolean gatewayService = jwt.getAudience().contains(properties.audience())
                    && "GATEWAY_SERVICE".equals(role);
            boolean apiConsumer = jwt.getAudience().contains(properties.apiConsumerAudience())
                    && "API_CONSUMER".equals(role) && "api_consumer".equals(jwt.getClaimAsString("token_use"))
                    && positiveLong(jwt.getClaim("consumer_id")) && positiveLong(jwt.getClaim("organization_id"));
            return gatewayService || apiConsumer ? OAuth2TokenValidatorResult.success()
                    : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Token contract is invalid", null));
        };
        return new DelegatingOAuth2TokenValidator<>(issuer, tokenContract);
    }

    private static boolean positiveLong(Object value) { return value instanceof Number number && number.longValue() > 0; }

    @Bean
    JwtDecoder gatewayJwtDecoder(GatewaySecurityProperties properties) {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withJwkSetUri(properties.jwksUri())
                .jwsAlgorithm(SignatureAlgorithm.RS256)
                .build();
        decoder.setJwtValidator(gatewayJwtValidator(properties));
        return decoder;
    }

    @Bean
    Converter<Jwt, ? extends AbstractAuthenticationToken> gatewayJwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(jwt -> {
            String role = jwt.getClaimAsString("role");
            return role == null ? List.of() : List.of(new SimpleGrantedAuthority("ROLE_" + role));
        });
        return converter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            Converter<Jwt, ? extends AbstractAuthenticationToken> gatewayJwtAuthenticationConverter) throws Exception {
        http.csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/health", "/health/**").permitAll()
                        .requestMatchers("/api/v1/gateway/configurations/**").hasRole("GATEWAY_SERVICE")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(resourceServer -> resourceServer
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(gatewayJwtAuthenticationConverter)));
        return http.build();
    }
}
