package Gatekeeper.API_management_Service.Service;
import Gatekeeper.API_management_Service.Entity.*;
import Gatekeeper.API_management_Service.Entity.enums.AuditResult;
import Gatekeeper.API_management_Service.Repository.ControlPlaneAuditRecordRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
@Service
public class ControlPlaneAuditService {
 private final ControlPlaneAuditRecordRepository repository;
 public ControlPlaneAuditService(ControlPlaneAuditRecordRepository repository){this.repository=repository;}
 @Transactional public ControlPlaneAuditRecord recordSuccess(Organization organization,String actor,String action,String resourceType,String resourceId,String correlationId,long durationMs,Map<String,Object> details){return repository.save(new ControlPlaneAuditRecord(organization,actor,action,resourceType,resourceId,correlationId,durationMs,AuditResult.SUCCESS,details));}
 @Transactional public ControlPlaneAuditRecord recordFailure(Organization organization,String actor,String action,String resourceType,String resourceId,String correlationId,long durationMs,Map<String,Object> details){return repository.save(new ControlPlaneAuditRecord(organization,actor,action,resourceType,resourceId,correlationId,durationMs,AuditResult.FAILURE,details));}
}
