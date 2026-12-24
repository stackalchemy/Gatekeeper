package Gatekeeper.API_management_Service.Repository;

import Gatekeeper.API_management_Service.Entity.ManagementUser;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ManagementUserRepository extends JpaRepository<ManagementUser, Long> {
    Optional<ManagementUser> findByUsernameAndEnabledTrue(String username);
    boolean existsByUsername(String username);
    boolean existsByOrganization_IdAndRole_Code(Long organizationId, ManagementRoleCode roleCode);
}
