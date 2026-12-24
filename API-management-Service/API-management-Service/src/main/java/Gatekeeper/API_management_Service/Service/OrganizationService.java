package Gatekeeper.API_management_Service.Service;

import Gatekeeper.API_management_Service.Entity.Organization;
import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import Gatekeeper.API_management_Service.Exception.ResourceNotFoundException;
import Gatekeeper.API_management_Service.Repository.OrganizationRepository;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.List;

@Service
@Transactional(readOnly = true)
public class OrganizationService {

    private final OrganizationRepository organizationRepository;
    private final ControlPlaneAuditService auditService;

    public OrganizationService(OrganizationRepository organizationRepository, ControlPlaneAuditService auditService) {
        this.organizationRepository = organizationRepository;
        this.auditService = auditService;
    }

    @Transactional
    public Organization create(ManagementUser actor, String name, String slug) {
        requirePlatformAdmin(actor);
        if (organizationRepository.existsBySlug(slug)) {
            throw new IllegalArgumentException("An organization with this slug already exists");
        }
        try {
            Organization organization = organizationRepository.saveAndFlush(new Organization(name, slug));
            auditService.recordSuccess(organization, actor.getUsername(), "CREATE_ORGANIZATION", "ORGANIZATION", organization.getSlug(), null, 0, null);
            return organization;
        } catch (DataIntegrityViolationException exception) {
            if (violatesSlugUniqueness(exception)) {
                throw new IllegalArgumentException(
                        "An organization with this slug already exists", exception);
            }
            throw exception;
        }
    }

    public Optional<Organization> findBySlug(ManagementUser actor, String slug) {
        requireEnabledManagementUser(actor);
        if (actor.hasRole(ManagementRoleCode.PLATFORM_ADMIN)) return organizationRepository.findBySlug(slug);
        if (actor.hasRole(ManagementRoleCode.TENANT_ADMIN)) {
            return organizationRepository.findById(actor.getOrganizationId()).filter(organization -> organization.getSlug().equals(slug));
        }
        throw new SecurityException("Gateway identity cannot read organization records");
    }

    public Optional<Organization> findById(ManagementUser actor, Long id) {
        requireEnabledManagementUser(actor);
        if (actor.hasRole(ManagementRoleCode.PLATFORM_ADMIN)) return organizationRepository.findById(id);
        if (actor.hasRole(ManagementRoleCode.TENANT_ADMIN) && id.equals(actor.getOrganizationId())) return organizationRepository.findById(id);
        throw new SecurityException("User cannot read this organization");
    }

    public List<Organization> findAll(ManagementUser actor) {
        requirePlatformAdmin(actor);
        return organizationRepository.findAll();
    }

    @Transactional public Organization activate(ManagementUser actor, Long id) { requirePlatformAdmin(actor); Organization org=get(id); org.activate(); auditService.recordSuccess(org,actor.getUsername(),"ACTIVATE_ORGANIZATION","ORGANIZATION",org.getSlug(),null,0,null); return org; }
    @Transactional public Organization suspend(ManagementUser actor, Long id) { requirePlatformAdmin(actor); Organization org=get(id); org.suspend(); auditService.recordSuccess(org,actor.getUsername(),"SUSPEND_ORGANIZATION","ORGANIZATION",org.getSlug(),null,0,null); return org; }
    @Transactional public Organization softDelete(ManagementUser actor, Long id) { requirePlatformAdmin(actor); Organization org=get(id); org.softDelete(); auditService.recordSuccess(org,actor.getUsername(),"DELETE_ORGANIZATION","ORGANIZATION",org.getSlug(),null,0,null); return org; }
    private Organization get(Long id) { return organizationRepository.findById(id).orElseThrow(() -> new ResourceNotFoundException("Organization does not exist")); }
    private void requirePlatformAdmin(ManagementUser actor) { if(actor==null||!actor.isEnabled()||!actor.hasRole(ManagementRoleCode.PLATFORM_ADMIN)) throw new SecurityException("An enabled platform administrator is required"); }
    private void requireEnabledManagementUser(ManagementUser actor) { if(actor==null||!actor.isEnabled()) throw new SecurityException("An enabled management user is required"); }

    private boolean violatesSlugUniqueness(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException violation
                    && "uk_organizations_slug".equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }
}
