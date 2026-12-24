package Gatekeeper.API_management_Service.Repository;
import Gatekeeper.API_management_Service.Entity.ControlPlaneAuditRecord;
import org.springframework.data.repository.Repository;
import java.util.*;
public interface ControlPlaneAuditRecordRepository extends Repository<ControlPlaneAuditRecord,Long> {
 ControlPlaneAuditRecord save(ControlPlaneAuditRecord record);
 List<ControlPlaneAuditRecord> findAllByOrganization_IdOrderByCreatedAtDesc(Long organizationId);
}
