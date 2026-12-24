package Gatekeeper.API_management_Service.Entity;

import Gatekeeper.API_management_Service.Entity.enums.AuditResult;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name="control_plane_audit_records",indexes={@Index(name="ix_audit_org_created",columnList="organization_id,created_at"),@Index(name="ix_audit_resource",columnList="resource_type,resource_id,created_at"),@Index(name="ix_audit_correlation",columnList="correlation_id")})
public class ControlPlaneAuditRecord {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY) @JoinColumn(name="organization_id",foreignKey=@ForeignKey(name="fk_control_plane_audit_organization")) private Organization organization;
 @Column(nullable=false,length=150) private String actor;
 @Column(nullable=false,length=64) private String action;
 @Column(name="resource_type",nullable=false,length=64) private String resourceType;
 @Column(name="resource_id",length=128) private String resourceId;
 @Column(name="correlation_id",length=128) private String correlationId;
 @Column(name="duration_ms") private Long durationMs;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=16) private AuditResult result;
 @JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="json") private Map<String,Object> details;
 @Column(name="created_at",nullable=false) private LocalDateTime createdAt;
 protected ControlPlaneAuditRecord(){}
 public ControlPlaneAuditRecord(Organization organization,String actor,String action,String resourceType,String resourceId,String correlationId,Long durationMs,AuditResult result,Map<String,Object> details){this.organization=organization;this.actor=actor;this.action=action;this.resourceType=resourceType;this.resourceId=resourceId;this.correlationId=correlationId;this.durationMs=durationMs;this.result=result;this.details=details==null?null:Map.copyOf(details);}
 public Long getId(){return id;} public Organization getOrganization(){return organization;} public String getActor(){return actor;} public String getAction(){return action;} public String getResourceType(){return resourceType;} public String getResourceId(){return resourceId;} public String getCorrelationId(){return correlationId;} public Long getDurationMs(){return durationMs;} public AuditResult getResult(){return result;} public Map<String,Object> getDetails(){return details;} public LocalDateTime getCreatedAt(){return createdAt;}
 @PrePersist protected void onCreate(){createdAt=LocalDateTime.now();}
}
