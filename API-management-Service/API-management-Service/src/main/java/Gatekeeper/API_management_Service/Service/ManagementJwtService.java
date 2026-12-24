package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Configuration.JwtKeyManager;
import Gatekeeper.API_management_Service.Configuration.JwtProperties;
import Gatekeeper.API_management_Service.DTO.Auth.AccessTokenResponse;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.*;

@Service
public class ManagementJwtService {
    private final JwtEncoder encoder;
    private final JwtProperties properties;
    private final JwtKeyManager keys;

    public ManagementJwtService(JwtEncoder encoder, JwtProperties properties, JwtKeyManager keys) {
        this.encoder = encoder; this.properties = properties; this.keys = keys;
    }

    public AccessTokenResponse issue(ManagementUser user, boolean gatewayAudience) {
        Instant now = Instant.now();
        Instant expires = now.plus(properties.getAccessTokenTtl());
        ManagementRoleCode role = user.getRole().getCode();
        Map<String, Object> claims = new HashMap<>();
        claims.put("user_id", user.getId());
        claims.put("role", role.name());
        if (role == ManagementRoleCode.TENANT_ADMIN) claims.put("organization_id", user.getOrganizationId());
        JwtClaimsSet claimSet = JwtClaimsSet.builder().issuer(properties.getIssuer())
                .audience(List.of(gatewayAudience ? properties.getGatewayAudience() : properties.getManagementAudience()))
                .subject(user.getUsername()).issuedAt(now).expiresAt(expires).id(UUID.randomUUID().toString())
                .claims(map -> map.putAll(claims)).build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(keys.activeKeyId()).build();
        String token = encoder.encode(JwtEncoderParameters.from(header, claimSet)).getTokenValue();
        return new AccessTokenResponse(token, "Bearer", properties.getAccessTokenTtl().toSeconds());
    }
}
