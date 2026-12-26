package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.DTO.Auth.AccessTokenResponse;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ManagementAuthenticationService {
    private final ManagementUserService users;
    private final PasswordEncoder passwordEncoder;
    private final ManagementJwtService tokens;
    private final ControlPlaneAuditService audit;
    private final ApiConsumerService apiConsumers;

    public ManagementAuthenticationService(ManagementUserService users, PasswordEncoder passwordEncoder,
                                           ManagementJwtService tokens, ControlPlaneAuditService audit,
                                           ApiConsumerService apiConsumers) {
        this.users = users; this.passwordEncoder = passwordEncoder; this.tokens = tokens; this.audit = audit;
        this.apiConsumers = apiConsumers;
    }

    @Transactional
    public AccessTokenResponse login(String username, String password) {
        ManagementUser user = users.findEnabledByUsername(username)
                .filter(candidate -> !candidate.hasRole(ManagementRoleCode.GATEWAY_SERVICE))
                .filter(candidate -> candidate.matchesPassword(password, passwordEncoder))
                .orElseThrow(() -> new BadCredentialsException("Invalid username or password"));
        audit.recordSuccess(user.getOrganization(), user.getUsername(), "AUTHENTICATE_MANAGEMENT_USER", "MANAGEMENT_USER", user.getUsername(), null, 0L, null);
        return tokens.issue(user, false);
    }

    @Transactional
    public AccessTokenResponse gatewayToken(String clientId, String clientSecret) {
        ManagementUser client = users.findEnabledByUsername(clientId)
                .filter(candidate -> candidate.hasRole(ManagementRoleCode.GATEWAY_SERVICE))
                .filter(candidate -> candidate.matchesPassword(clientSecret, passwordEncoder))
                .orElseThrow(() -> new BadCredentialsException("Invalid client credentials"));
        audit.recordSuccess(null, client.getUsername(), "AUTHENTICATE_GATEWAY_SERVICE", "MANAGEMENT_USER", client.getUsername(), null, 0L, null);
        return tokens.issue(client, true);
    }

    @Transactional
    public AccessTokenResponse apiConsumerToken(String clientId, String clientSecret) {
        var consumer = apiConsumers.authenticate(clientId, clientSecret);
        audit.recordSuccess(null, consumer.getClientId(), "AUTHENTICATE_API_CONSUMER", "API_CONSUMER",
                consumer.getClientId(), null, 0L, null);
        return tokens.issueApiConsumer(consumer);
    }
}
