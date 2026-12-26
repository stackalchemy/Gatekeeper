package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Entity.ApiConsumer;
import Gatekeeper.API_management_Service.Entity.Organization;
import Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus;
import Gatekeeper.API_management_Service.Repository.ApiConsumerRepository;
import Gatekeeper.API_management_Service.Repository.OrganizationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ApiConsumerStatusTest {
    @Mock ApiConsumerRepository consumers;
    @Mock OrganizationRepository organizations;
    @Mock PasswordEncoder encoder;
    @Mock ControlPlaneAuditService audit;

    @Test
    void statusRequiresEnabledConsumerMatchingActiveOrganization() {
        ApiConsumerService service = new ApiConsumerService(consumers, organizations, encoder, audit);
        ApiConsumer active = org.mockito.Mockito.mock(ApiConsumer.class);
        Organization organization = org.mockito.Mockito.mock(Organization.class);
        when(consumers.findById(5L)).thenReturn(Optional.of(active));
        when(active.isEnabled()).thenReturn(true);
        when(active.getOrganizationId()).thenReturn(7L);
        when(organizations.findById(7L)).thenReturn(Optional.of(organization));
        when(organization.getStatus()).thenReturn(OrganizationStatus.ACTIVE);
        assertThat(service.isActiveForOrganization(5L, 7L)).isTrue();
        assertThat(service.isActiveForOrganization(5L, 8L)).isFalse();

        when(active.isEnabled()).thenReturn(false);
        assertThat(service.isActiveForOrganization(5L, 7L)).isFalse();
    }
}
