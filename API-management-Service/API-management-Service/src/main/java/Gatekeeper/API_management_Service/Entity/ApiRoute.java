package Gatekeeper.API_management_Service.Entity;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Entity
@Table(name = "api_routes",
        uniqueConstraints = @UniqueConstraint(name = "uk_api_routes_organization_route",
                columnNames = {"organization_id", "route_id"}),
        indexes = {
                @Index(name = "ix_api_routes_organization_active", columnList = "organization_id, active"),
                @Index(name = "ix_api_routes_path", columnList = "path_pattern")
        })
public class ApiRoute {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "organization_id", nullable = false,
            foreignKey = @ForeignKey(name = "fk_api_routes_organization"))
    private Organization organization;

    @Column(name = "route_id", nullable = false, length = 100)
    private String routeId;

    @Column(nullable = false, length = 150)
    private String name;

    @Column(name = "path_pattern", nullable = false, length = 255)
    private String pathPattern;

    @Column(name = "target_base_url", nullable = false, length = 512)
    private String targetBaseUrl;

    @Column(name = "target_path_prefix", nullable = false, length = 255)
    private String targetPathPrefix;

    @Column(name = "requests_per_minute", nullable = false)
    private int requestsPerMinute;

    @Column(name = "response_timeout_ms", nullable = false)
    private int responseTimeoutMs;

    @Column(name = "idempotency_enabled", nullable = false)
    private boolean idempotencyEnabled;

    @Column(nullable = false)
    private boolean active;

    @Column(name = "configuration_version", nullable = false)
    private int configurationVersion;

    @OneToMany(mappedBy = "route", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("httpMethod ASC")
    private List<RouteAllowedMethod> allowedMethods = new ArrayList<>();

    @OneToMany(mappedBy = "route", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("executionOrder ASC")
    private List<RouteHeaderRule> headerRules = new ArrayList<>();

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    protected ApiRoute() {}

    public ApiRoute(Organization organization, String routeId, String name, String pathPattern,
                    String targetBaseUrl, String targetPathPrefix, int requestsPerMinute,
                    int responseTimeoutMs, boolean idempotencyEnabled,
                    Collection<String> methods, Collection<RouteHeaderRule.Spec> rules) {
        this.organization = organization;
        this.routeId = routeId;
        applyConfiguration(name, pathPattern, targetBaseUrl, targetPathPrefix,
                requestsPerMinute, responseTimeoutMs, idempotencyEnabled, methods, rules);
        this.configurationVersion = 1;
    }

    public void applyConfiguration(String name, String pathPattern, String targetBaseUrl,
                                   String targetPathPrefix, int requestsPerMinute,
                                   int responseTimeoutMs, boolean idempotencyEnabled,
                                   Collection<String> methods, Collection<RouteHeaderRule.Spec> rules) {
        this.name = name;
        this.pathPattern = pathPattern;
        this.targetBaseUrl = targetBaseUrl;
        this.targetPathPrefix = targetPathPrefix == null ? "" : targetPathPrefix;
        this.requestsPerMinute = requestsPerMinute;
        this.responseTimeoutMs = responseTimeoutMs;
        this.idempotencyEnabled = idempotencyEnabled;
        replaceMethods(methods);
        replaceHeaderRules(rules);
    }

    private void replaceMethods(Collection<String> methods) {
        Set<String> desired = methods == null ? Set.of() : new LinkedHashSet<>(methods);
        allowedMethods.removeIf(existing -> !desired.contains(existing.getHttpMethod()));
        Set<String> existing = allowedMethods.stream()
                .map(RouteAllowedMethod::getHttpMethod)
                .collect(java.util.stream.Collectors.toSet());
        desired.stream().filter(method -> !existing.contains(method))
                .map(method -> new RouteAllowedMethod(this, method))
                .forEach(allowedMethods::add);
    }

    private void replaceHeaderRules(Collection<RouteHeaderRule.Spec> rules) {
        headerRules.clear();
        if (rules != null) {
            int order = 0;
            for (RouteHeaderRule.Spec rule : rules) {
                headerRules.add(new RouteHeaderRule(this, order++, rule.operation(),
                        rule.headerName(), rule.headerValue()));
            }
        }
    }

    public int nextConfigurationVersion() { return ++configurationVersion; }
    public void activate() { active = true; }
    public void deactivate() { active = false; }

    public Long getId() { return id; }
    public Organization getOrganization() { return organization; }
    public Long getOrganizationId() { return organization == null ? null : organization.getId(); }
    public String getRouteId() { return routeId; }
    public String getName() { return name; }
    public String getPathPattern() { return pathPattern; }
    public String getTargetBaseUrl() { return targetBaseUrl; }
    public String getTargetPathPrefix() { return targetPathPrefix; }
    public int getRequestsPerMinute() { return requestsPerMinute; }
    public int getResponseTimeoutMs() { return responseTimeoutMs; }
    public boolean isIdempotencyEnabled() { return idempotencyEnabled; }
    public boolean isActive() { return active; }
    public int getConfigurationVersion() { return configurationVersion; }
    public List<RouteAllowedMethod> getAllowedMethods() { return List.copyOf(allowedMethods); }
    public List<RouteHeaderRule> getHeaderRules() { return List.copyOf(headerRules); }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }

    @PrePersist
    protected void onCreate() {
        LocalDateTime now = LocalDateTime.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() { updatedAt = LocalDateTime.now(); }
}
