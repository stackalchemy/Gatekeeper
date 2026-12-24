package Gatekeeper.API_management_Service.Repository;

import Gatekeeper.API_management_Service.Entity.Organization;
import Gatekeeper.API_management_Service.Entity.ManagementRole;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import Gatekeeper.API_management_Service.Service.OrganizationService;
import Gatekeeper.API_management_Service.Service.ControlPlaneAuditService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import({OrganizationService.class, ControlPlaneAuditService.class})
class OrganizationRepositoryTest {

    @Autowired
    private OrganizationRepository organizationRepository;

    @Autowired
    private OrganizationService organizationService;

    @Autowired private ManagementRoleRepository roleRepository;
    private ManagementUser platformAdmin;

    @org.junit.jupiter.api.BeforeEach
    void createPlatformActor() {
        ManagementRole role = roleRepository.saveAndFlush(new ManagementRole(ManagementRoleCode.PLATFORM_ADMIN, "Platform administrator"));
        platformAdmin = new ManagementUser(null, role, "platform-admin", "encoded-hash");
    }

    @Test
    void savesOrganizationWithPendingStatusAndTimestamps() {
        Organization saved = organizationRepository.saveAndFlush(
                new Organization("Acme Corporation", "acme"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getStatus()).isEqualTo(OrganizationStatus.PENDING);
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
    }

    @Test
    void findsOrganizationBySlug() {
        organizationRepository.saveAndFlush(new Organization("Acme Corporation", "acme"));

        assertThat(organizationRepository.findBySlug("acme"))
                .isPresent()
                .get()
                .extracting(Organization::getName)
                .isEqualTo("Acme Corporation");
    }

    @Test
    void reportsWhetherSlugExists() {
        organizationRepository.saveAndFlush(new Organization("Acme Corporation", "acme"));

        assertThat(organizationRepository.existsBySlug("acme")).isTrue();
        assertThat(organizationRepository.existsBySlug("other")).isFalse();
    }

    @Test
    void serviceCreatesAndRetrievesOrganizationBySlug() {
        Organization created = organizationService.create(platformAdmin, "Acme Corporation", "acme");

        assertThat(organizationService.findBySlug(platformAdmin, "acme"))
                .contains(created);
    }

    @Test
    void serviceRejectsDuplicateSlug() {
        organizationService.create(platformAdmin, "Acme Corporation", "acme");

        assertThatThrownBy(() -> organizationService.create(platformAdmin, "Another Acme", "acme"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("An organization with this slug already exists");
    }

    @Test
    void tenantOrganizationLookupDoesNotRevealOtherOrganizations() {
        Organization owned = organizationService.create(platformAdmin, "Acme Corporation", "acme");
        Organization other = organizationService.create(platformAdmin, "Other Corporation", "other");
        ManagementRole tenantRole = roleRepository.saveAndFlush(new ManagementRole(ManagementRoleCode.TENANT_ADMIN, "Tenant administrator"));
        ManagementUser tenant = new ManagementUser(owned, tenantRole, "acme-admin", "encoded-hash");

        assertThat(organizationService.findBySlug(tenant, "acme")).contains(owned);
        assertThat(organizationService.findBySlug(tenant, "other")).isEmpty();
        assertThat(other.getId()).isNotEqualTo(owned.getId());
    }
}
