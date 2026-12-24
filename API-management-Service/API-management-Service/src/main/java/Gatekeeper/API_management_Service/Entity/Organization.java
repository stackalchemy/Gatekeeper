
package Gatekeeper.API_management_Service.Entity;

import Gatekeeper.API_management_Service.Entity.enums.OrganizationStatus;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "organizations",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_organizations_slug",
                        columnNames = "slug"
                )
        }
)
public class Organization {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(nullable = false, length = 100)
    private String slug;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private OrganizationStatus status;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    protected Organization() {
        // Required by JPA
    }

    public Organization(String name, String slug) {
        this.name = name;
        this.slug = slug;
        this.status = OrganizationStatus.PENDING;
    }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public OrganizationStatus getStatus() { return status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public LocalDateTime getDeletedAt() { return deletedAt; }

    public void activate() { if (status == OrganizationStatus.DELETED) throw new IllegalStateException("Deleted organization cannot be activated"); status = OrganizationStatus.ACTIVE; }
    public void suspend() { if (status == OrganizationStatus.DELETED) throw new IllegalStateException("Deleted organization cannot be suspended"); status = OrganizationStatus.SUSPENDED; }
    public void softDelete() { status = OrganizationStatus.DELETED; deletedAt = LocalDateTime.now(); }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();

        this.createdAt = now;
        this.updatedAt = now;

        if (this.status == null) {
            this.status = OrganizationStatus.PENDING;
        }
    }

    @PreUpdate
    protected void onUpdate() {
        this.updatedAt = LocalDateTime.now();
    }

}
