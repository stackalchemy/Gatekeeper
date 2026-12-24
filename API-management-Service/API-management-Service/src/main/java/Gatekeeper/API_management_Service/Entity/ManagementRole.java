package Gatekeeper.API_management_Service.Entity;

import Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode;
import jakarta.persistence.*;

@Entity
@Table(name = "management_roles", uniqueConstraints = @UniqueConstraint(
        name = "uk_management_roles_code", columnNames = "code"))
public class ManagementRole {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private ManagementRoleCode code;

    @Column(nullable = false, length = 255)
    private String description;

    protected ManagementRole() {}

    public ManagementRole(ManagementRoleCode code, String description) {
        this.code = code;
        this.description = description;
    }

    public Long getId() { return id; }
    public ManagementRoleCode getCode() { return code; }
    public String getDescription() { return description; }
}
