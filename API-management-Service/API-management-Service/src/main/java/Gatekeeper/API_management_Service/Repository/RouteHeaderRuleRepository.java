package Gatekeeper.API_management_Service.Repository;
import Gatekeeper.API_management_Service.Entity.RouteHeaderRule;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface RouteHeaderRuleRepository extends JpaRepository<RouteHeaderRule,Long> { List<RouteHeaderRule> findAllByRoute_IdOrderByExecutionOrderAsc(Long routeId); }
