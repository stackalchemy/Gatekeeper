package Gatekeeper.API_management_Service.Entity;

import Gatekeeper.API_management_Service.Entity.enums.RouteChangeType;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name="route_configuration_versions", uniqueConstraints=@UniqueConstraint(name="uk_route_configuration_versions_sequence", columnNames={"organization_id","route_id","version_number"}), indexes=@Index(name="ix_route_versions_route", columnList="organization_id,route_id,version_number"))
public class RouteConfigurationVersion {
 @Id @GeneratedValue(strategy=GenerationType.IDENTITY) private Long id;
 @ManyToOne(fetch=FetchType.LAZY,optional=false) @JoinColumn(name="organization_id",nullable=false,foreignKey=@ForeignKey(name="fk_route_configuration_versions_organization")) private Organization organization;
 @Column(name="route_id",nullable=false,length=100) private String routeId;
 @Column(name="version_number",nullable=false) private int versionNumber;
 @Enumerated(EnumType.STRING) @Column(name="change_type",nullable=false,length=16) private RouteChangeType changeType;
 @JdbcTypeCode(SqlTypes.JSON) @Column(name="configuration_snapshot",nullable=false,columnDefinition="json") private Map<String,Object> configurationSnapshot;
 @Column(name="created_at",nullable=false) private LocalDateTime createdAt;
 protected RouteConfigurationVersion(){}
 public RouteConfigurationVersion(Organization organization,String routeId,int versionNumber,RouteChangeType changeType,Map<String,Object> snapshot){this.organization=organization;this.routeId=routeId;this.versionNumber=versionNumber;this.changeType=changeType;this.configurationSnapshot=Map.copyOf(snapshot);}
 public Long getId(){return id;} public Organization getOrganization(){return organization;} public String getRouteId(){return routeId;} public int getVersionNumber(){return versionNumber;} public RouteChangeType getChangeType(){return changeType;} public Map<String,Object> getConfigurationSnapshot(){return configurationSnapshot;} public LocalDateTime getCreatedAt(){return createdAt;}
 @PrePersist protected void onCreate(){createdAt=LocalDateTime.now();}
}
