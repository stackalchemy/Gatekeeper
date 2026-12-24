package Gatekeeper.API_management_Service.Entity;

import Gatekeeper.API_management_Service.Entity.enums.HeaderRuleOperation;
import jakarta.persistence.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "route_header_rules",
        uniqueConstraints = @UniqueConstraint(name = "uk_route_header_rules_order",
                columnNames = {"api_route_id", "execution_order"}),
        indexes = @Index(name = "ix_route_header_rules_route", columnList = "api_route_id"))
public class RouteHeaderRule {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "api_route_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_route_header_rules_route"))
    private ApiRoute route;

    @Column(name = "execution_order", nullable = false)
    private int executionOrder;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private HeaderRuleOperation operation;

    @Column(name = "header_name", nullable = false, length = 255)
    private String headerName;

    @Column(name = "header_value", columnDefinition = "TEXT")
    private String headerValue;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    protected RouteHeaderRule() {}

    public RouteHeaderRule(ApiRoute route, int executionOrder,
                           HeaderRuleOperation operation, String headerName, String headerValue) {
        this.route = route;
        this.executionOrder = executionOrder;
        this.operation = operation;
        this.headerName = headerName;
        this.headerValue = headerValue;
    }

    public Long getId() { return id; }
    public ApiRoute getRoute() { return route; }
    public int getExecutionOrder() { return executionOrder; }
    public HeaderRuleOperation getOperation() { return operation; }
    public String getHeaderName() { return headerName; }
    public String getHeaderValue() { return headerValue; }

    @PrePersist
    protected void onCreate() { createdAt = LocalDateTime.now(); }

    public record Spec(HeaderRuleOperation operation, String headerName, String headerValue) {}
}
