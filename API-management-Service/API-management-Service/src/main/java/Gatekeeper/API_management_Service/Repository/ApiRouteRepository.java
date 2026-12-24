package Gatekeeper.API_management_Service.Repository;
import Gatekeeper.API_management_Service.Entity.ApiRoute;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.*;
public interface ApiRouteRepository extends JpaRepository<ApiRoute,Long> {
 Optional<ApiRoute> findByOrganization_IdAndRouteId(Long organizationId,String routeId);
 List<ApiRoute> findAllByOrganization_IdAndActiveTrue(Long organizationId);
 List<ApiRoute> findAllByOrganization_Id(Long organizationId);
 List<ApiRoute> findAllByOrganization_IdAndOrganization_StatusAndActiveTrue(Long organizationId, Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus status);
 boolean existsByOrganization_IdAndRouteId(Long organizationId,String routeId);
 @Lock(LockModeType.PESSIMISTIC_WRITE) @Query("select r from ApiRoute r where r.organization.id=:org and r.routeId=:route") Optional<ApiRoute> findForUpdate(@Param("org") Long organizationId,@Param("route") String routeId);
}
