package Gatekeeper.API_management_Service.Entity;

import jakarta.persistence.*;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDateTime;

@Entity
@Table(name = "api_consumers", uniqueConstraints =
        @UniqueConstraint(name = "uk_api_consumers_client_id", columnNames = "client_id"),
        indexes = @Index(name = "ix_api_consumers_organization_enabled", columnList = "organization_id, enabled"))
public class ApiConsumer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_api_consumers_organization"))
    private Organization organization;

    @Column(name = "client_id", nullable = false, length = 100)
    private String clientId;

    @Column(name = "secret_hash", nullable = false, length = 255)
    private String secretHash;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ApiConsumer() { }

    public ApiConsumer(Organization organization, String clientId, String secretHash) {
        if (organization == null) throw new IllegalArgumentException("API consumer must belong to an organization");
        this.organization = organization;
        this.clientId = clientId;
        this.secretHash = secretHash;
    }

    public Long getId() { return id; }
    public Long getOrganizationId() { return organization == null ? null : organization.getId(); }
    public String getClientId() { return clientId; }
    public boolean isEnabled() { return enabled; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public boolean matchesSecret(String candidate, PasswordEncoder encoder) {
        return candidate != null && encoder.matches(candidate, secretHash);
    }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = LocalDateTime.now(); }
}
