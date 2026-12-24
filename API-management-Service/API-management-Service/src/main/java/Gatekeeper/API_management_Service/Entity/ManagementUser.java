package Gatekeeper.API_management_Service.Entity;

import jakarta.persistence.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.time.LocalDateTime;

@Entity
@Table(name = "management_users", uniqueConstraints = {
        @UniqueConstraint(name = "uk_management_users_username", columnNames = "username"),
        @UniqueConstraint(name = "uk_management_users_organization", columnNames = "organization_id")
}, indexes = @Index(name = "ix_management_users_role_enabled", columnList = "role_id, enabled"))
public class ManagementUser {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "organization_id", foreignKey = @ForeignKey(name = "fk_management_users_organization"))
    private Organization organization;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "role_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_management_users_role"))
    private ManagementRole role;

    @Column(nullable = false, length = 100)
    private String username;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(nullable = false)
    private boolean enabled;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ManagementUser() {}

    public ManagementUser(Organization organization, ManagementRole role,
                          String username, String passwordHash) {
        if (role == null || (role.getCode() == Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode.TENANT_ADMIN) != (organization != null)) {
            throw new IllegalArgumentException("Only tenant administrators may belong to an organization");
        }
        this.organization = organization;
        this.role = role;
        this.username = username;
        this.passwordHash = passwordHash;
        this.enabled = true;
    }

    public Long getId() { return id; }
    public Organization getOrganization() { return organization; }
    public Long getOrganizationId() { return organization == null ? null : organization.getId(); }
    public ManagementRole getRole() { return role; }
    public String getUsername() { return username; }
    public boolean isEnabled() { return enabled; }
    public boolean matchesPassword(String candidate, PasswordEncoder passwordEncoder) { return candidate != null && passwordEncoder.matches(candidate, passwordHash); }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    public boolean hasRole(Gatekeeper.API_management_Service.Entity.enums.ManagementRoleCode code) {
        return role != null && role.getCode() == code;
    }

    public void disable() { this.enabled = false; }
    public void enable() { this.enabled = true; }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = LocalDateTime.now(); }
}
