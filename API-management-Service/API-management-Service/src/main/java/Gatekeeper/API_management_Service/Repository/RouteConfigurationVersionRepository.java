package Gatekeeper.API_management_Service.Repository;
import Gatekeeper.API_management_Service.Entity.RouteConfigurationVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface RouteConfigurationVersionRepository extends JpaRepository<RouteConfigurationVersion,Long> {
 List<RouteConfigurationVersion> findAllByOrganization_IdAndRouteIdOrderByVersionNumberAsc(Long organizationId,String routeId);
 boolean existsByOrganization_IdAndRouteIdAndVersionNumber(Long organizationId,String routeId,int versionNumber);
}
