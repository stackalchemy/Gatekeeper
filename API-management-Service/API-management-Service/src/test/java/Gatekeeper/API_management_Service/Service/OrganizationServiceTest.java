package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Repository.OrganizationRepository;
import Gatekeeper.API_management_Service.Entity.ManagementRole;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import Gatekeeper.API_management_Service.Service.ControlPlaneAuditService;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.dao.DataIntegrityViolationException;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OrganizationServiceTest {

    @Mock
    private OrganizationRepository organizationRepository;

    @Mock private ControlPlaneAuditService auditService;

    @InjectMocks
    private OrganizationService organizationService;

    @Test
    void translatesConcurrentSlugConstraintViolation() {
        when(organizationRepository.existsBySlug("acme")).thenReturn(false);
        when(organizationRepository.saveAndFlush(any())).thenThrow(
                new DataIntegrityViolationException("duplicate slug",
                        new ConstraintViolationException("duplicate slug",
                                new SQLException("duplicate slug"), "uk_organizations_slug")));

        assertThatThrownBy(() -> organizationService.create(platformAdmin(), "Acme", "acme"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("An organization with this slug already exists");
    }

    @Test
    void rethrowsUnrelatedIntegrityViolations() {
        DataIntegrityViolationException persistenceFailure =
                new DataIntegrityViolationException("name cannot be null");
        when(organizationRepository.existsBySlug("acme")).thenReturn(false);
        when(organizationRepository.saveAndFlush(any())).thenThrow(persistenceFailure);

        assertThatThrownBy(() -> organizationService.create(platformAdmin(), null, "acme"))
                .isSameAs(persistenceFailure);
    }

    private ManagementUser platformAdmin() { return new ManagementUser(null, new ManagementRole(ManagementRoleCode.PLATFORM_ADMIN,"Platform administrator"),"platform-admin","encoded-hash"); }
}
