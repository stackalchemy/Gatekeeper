package Gatekeeper.API_management_Service.Repository;

import Gatekeeper.API_management_Service.Entity.ManagementRole;
import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ManagementRoleRepository extends JpaRepository<ManagementRole, Long> {
    Optional<ManagementRole> findByCode(ManagementRoleCode code);
}
