package Gatekeeper.API_management_Service.Repository;

import Gatekeeper.API_management_Service.Entity.ApiConsumer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface ApiConsumerRepository extends JpaRepository<ApiConsumer, Long> {
    Optional<ApiConsumer> findByClientIdAndEnabledTrue(String clientId);
    Optional<ApiConsumer> findByOrganization_IdAndClientId(Long organizationId, String clientId);
    boolean existsByClientId(String clientId);
}
