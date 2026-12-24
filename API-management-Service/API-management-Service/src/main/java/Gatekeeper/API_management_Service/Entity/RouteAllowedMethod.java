package Gatekeeper.API_management_Service.Entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "route_allowed_methods",
        uniqueConstraints = @UniqueConstraint(name = "uk_route_allowed_methods_route_method",
                columnNames = {"api_route_id", "http_method"}),
        indexes = @Index(name = "ix_route_allowed_methods_route", columnList = "api_route_id"))
public class RouteAllowedMethod {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "api_route_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_route_allowed_methods_route"))
    private ApiRoute route;

    @Column(name = "http_method", nullable = false, length = 16)
    private String httpMethod;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected RouteAllowedMethod() {}

    public RouteAllowedMethod(ApiRoute route, String httpMethod) {
        this.route = route;
        this.httpMethod = httpMethod;
    }

    public Long getId() { return id; }
    public ApiRoute getRoute() { return route; }
    public String getHttpMethod() { return httpMethod; }

    @PrePersist
    protected void onCreate() { createdAt = LocalDateTime.now(); }
}
