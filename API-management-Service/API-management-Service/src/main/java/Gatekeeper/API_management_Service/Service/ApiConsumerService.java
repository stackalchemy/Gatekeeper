package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Entity.ApiConsumer;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.Organization;
import Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus;
import Gatekeeper.API_management_Service.Exception.ResourceNotFoundException;
import Gatekeeper.API_management_Service.Repository.ApiConsumerRepository;
import Gatekeeper.API_management_Service.Repository.OrganizationRepository;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.util.Base64;

@Service
@Transactional(readOnly = true)
public class ApiConsumerService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final ApiConsumerRepository consumers;
    private final OrganizationRepository organizations;
    private final PasswordEncoder passwordEncoder;
    private final ControlPlaneAuditService audit;

    public ApiConsumerService(ApiConsumerRepository consumers, OrganizationRepository organizations,
                              PasswordEncoder passwordEncoder, ControlPlaneAuditService audit) {
        this.consumers = consumers;
        this.organizations = organizations;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
    }

    @Transactional
    public ProvisionedApiConsumer provision(ManagementUser actor, Long organizationId, String clientId) {
        Organization organization = authorizedOrganization(actor, organizationId);
        if (organization.getStatus() != OrganizationStatus.ACTIVE) {
            throw new IllegalStateException("API consumers can only be provisioned for an active organization");
        }
        if (clientId == null || clientId.isBlank() || clientId.length() > 100) {
            throw new IllegalArgumentException("Client ID must contain 1 to 100 characters");
        }
        if (consumers.existsByClientId(clientId)) throw new IllegalArgumentException("Client ID already exists");
        byte[] secretBytes = new byte[32];
        RANDOM.nextBytes(secretBytes);
        String secret = Base64.getUrlEncoder().withoutPadding().encodeToString(secretBytes);
        ApiConsumer consumer = consumers.saveAndFlush(new ApiConsumer(organization, clientId, passwordEncoder.encode(secret)));
        audit.recordSuccess(organization, actor.getUsername(), "CREATE_API_CONSUMER", "API_CONSUMER",
                clientId, null, 0L, null);
        return new ProvisionedApiConsumer(consumer, secret);
    }

    public ApiConsumer authenticate(String clientId, String clientSecret) {
        ApiConsumer consumer = consumers.findByClientIdAndEnabledTrue(clientId)
                .filter(candidate -> candidate.matchesSecret(clientSecret, passwordEncoder))
                .orElseThrow(() -> new org.springframework.security.authentication.BadCredentialsException("Invalid client credentials"));
        if (organizations.findById(consumer.getOrganizationId())
                .filter(candidate -> candidate.getStatus() == OrganizationStatus.ACTIVE)
                .isEmpty()) {
            throw new org.springframework.security.authentication.BadCredentialsException("Invalid client credentials");
        }
        return consumer;
    }

    /** Gateway-only status lookup used to revoke already-issued API-consumer tokens. */
    public boolean isActiveForOrganization(Long consumerId, Long organizationId) {
        if (consumerId == null || organizationId == null || consumerId <= 0 || organizationId <= 0) return false;
        return consumers.findById(consumerId)
                .filter(ApiConsumer::isEnabled)
                .filter(consumer -> organizationId.equals(consumer.getOrganizationId()))
                .flatMap(consumer -> organizations.findById(organizationId))
                .map(organization -> organization.getStatus() == OrganizationStatus.ACTIVE)
                .orElse(false);
    }

    @Transactional
    public void setEnabled(ManagementUser actor, Long organizationId, String clientId, boolean enabled) {
        Organization organization = authorizedOrganization(actor, organizationId);
        ApiConsumer consumer = consumers.findByOrganization_IdAndClientId(organizationId, clientId)
                .orElseThrow(() -> new ResourceNotFoundException("API consumer does not exist in this organization"));
        consumer.setEnabled(enabled);
        audit.recordSuccess(organization, actor.getUsername(), enabled ? "ENABLE_API_CONSUMER" : "DISABLE_API_CONSUMER",
                "API_CONSUMER", clientId, null, 0L, null);
    }

    private Organization authorizedOrganization(ManagementUser actor, Long organizationId) {
        if (actor == null || !actor.isEnabled() || organizationId == null) {
            throw new SecurityException("An enabled organization administrator is required");
        }
        boolean platform = actor.hasRole(Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode.PLATFORM_ADMIN);
        boolean tenant = actor.hasRole(Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode.TENANT_ADMIN)
                && organizationId.equals(actor.getOrganizationId());
        if (!platform && !tenant) throw new SecurityException("User cannot manage API consumers for this organization");
        return organizations.findById(organizationId)
                .orElseThrow(() -> new IllegalArgumentException("Organization does not exist"));
    }
}
