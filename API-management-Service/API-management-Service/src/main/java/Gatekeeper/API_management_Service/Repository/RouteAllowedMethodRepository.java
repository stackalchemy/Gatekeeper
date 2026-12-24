package Gatekeeper.API_management_Service.Repository;
import Gatekeeper.API_management_Service.Entity.RouteAllowedMethod;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface RouteAllowedMethodRepository extends JpaRepository<RouteAllowedMethod,Long> { List<RouteAllowedMethod> findAllByRoute_IdOrderByHttpMethodAsc(Long routeId); }
