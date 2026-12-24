CREATE TABLE IF NOT EXISTS organizations (
 id BIGINT NOT NULL AUTO_INCREMENT, name VARCHAR(150) NOT NULL, slug VARCHAR(100) NOT NULL,
 status VARCHAR(20) NOT NULL, created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL,
 deleted_at DATETIME(6) NULL, CONSTRAINT pk_organizations PRIMARY KEY (id),
 CONSTRAINT uk_organizations_slug UNIQUE (slug),
 CONSTRAINT ck_organizations_status CHECK(status IN ('PENDING','ACTIVE','SUSPENDED','DELETED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE management_roles (
 id BIGINT NOT NULL AUTO_INCREMENT, code VARCHAR(32) NOT NULL, description VARCHAR(255) NOT NULL,
 CONSTRAINT pk_management_roles PRIMARY KEY (id), CONSTRAINT uk_management_roles_code UNIQUE (code),
 CONSTRAINT ck_management_roles_code CHECK(code IN ('PLATFORM_ADMIN','TENANT_ADMIN','GATEWAY_SERVICE'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
INSERT INTO management_roles(code,description) VALUES ('PLATFORM_ADMIN','Platform-wide control-plane administrator'),('TENANT_ADMIN','Organization-scoped administrator'),('GATEWAY_SERVICE','Read-only gateway service identity');

CREATE TABLE management_users (
 id BIGINT NOT NULL AUTO_INCREMENT, organization_id BIGINT NULL, role_id BIGINT NOT NULL,
 username VARCHAR(100) NOT NULL, password_hash VARCHAR(255) NOT NULL, enabled BOOLEAN NOT NULL DEFAULT TRUE,
 created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL,
 CONSTRAINT pk_management_users PRIMARY KEY(id), CONSTRAINT uk_management_users_username UNIQUE(username),
 CONSTRAINT uk_management_users_organization UNIQUE(organization_id),
 CONSTRAINT fk_management_users_organization FOREIGN KEY(organization_id) REFERENCES organizations(id) ON DELETE RESTRICT,
 CONSTRAINT fk_management_users_role FOREIGN KEY(role_id) REFERENCES management_roles(id) ON DELETE RESTRICT,
 INDEX ix_management_users_role_enabled(role_id,enabled)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE api_routes (
 id BIGINT NOT NULL AUTO_INCREMENT, organization_id BIGINT NOT NULL, route_id VARCHAR(100) NOT NULL,
 name VARCHAR(150) NOT NULL, path_pattern VARCHAR(255) NOT NULL, target_base_url VARCHAR(512) NOT NULL,
 target_path_prefix VARCHAR(255) NOT NULL DEFAULT '', requests_per_minute INT NOT NULL, response_timeout_ms INT NOT NULL,
 idempotency_enabled BOOLEAN NOT NULL DEFAULT FALSE, active BOOLEAN NOT NULL DEFAULT FALSE, configuration_version INT NOT NULL DEFAULT 1,
 created_at DATETIME(6) NOT NULL, updated_at DATETIME(6) NOT NULL,
 CONSTRAINT pk_api_routes PRIMARY KEY(id), CONSTRAINT uk_api_routes_organization_route UNIQUE(organization_id,route_id),
 CONSTRAINT ck_api_routes_rate CHECK(requests_per_minute > 0), CONSTRAINT ck_api_routes_timeout CHECK(response_timeout_ms > 0),
 CONSTRAINT ck_api_routes_version CHECK(configuration_version > 0),
 CONSTRAINT fk_api_routes_organization FOREIGN KEY(organization_id) REFERENCES organizations(id) ON DELETE RESTRICT,
 INDEX ix_api_routes_organization_active(organization_id,active), INDEX ix_api_routes_path(path_pattern)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE route_allowed_methods (
 id BIGINT NOT NULL AUTO_INCREMENT, api_route_id BIGINT NOT NULL, http_method VARCHAR(16) NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT pk_route_allowed_methods PRIMARY KEY(id), CONSTRAINT uk_route_allowed_methods_route_method UNIQUE(api_route_id,http_method),
 CONSTRAINT ck_route_allowed_methods_upper CHECK(http_method=UPPER(http_method)),
 CONSTRAINT fk_route_allowed_methods_route FOREIGN KEY(api_route_id) REFERENCES api_routes(id) ON DELETE CASCADE,
 INDEX ix_route_allowed_methods_route(api_route_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE route_header_rules (
 id BIGINT NOT NULL AUTO_INCREMENT, api_route_id BIGINT NOT NULL, execution_order INT NOT NULL,
 operation VARCHAR(16) NOT NULL, header_name VARCHAR(255) NOT NULL, header_value TEXT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT pk_route_header_rules PRIMARY KEY(id), CONSTRAINT uk_route_header_rules_order UNIQUE(api_route_id,execution_order),
 CONSTRAINT ck_route_header_rules_operation CHECK(operation IN ('ADD','REMOVE')), CONSTRAINT ck_route_header_rules_order CHECK(execution_order >= 0),
 CONSTRAINT ck_route_header_rules_value CHECK((operation='ADD' AND header_value IS NOT NULL) OR (operation='REMOVE' AND header_value IS NULL)),
 CONSTRAINT fk_route_header_rules_route FOREIGN KEY(api_route_id) REFERENCES api_routes(id) ON DELETE CASCADE,
 INDEX ix_route_header_rules_route(api_route_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE route_configuration_versions (
 id BIGINT NOT NULL AUTO_INCREMENT, organization_id BIGINT NOT NULL, route_id VARCHAR(100) NOT NULL,
 version_number INT NOT NULL, change_type VARCHAR(16) NOT NULL, configuration_snapshot JSON NOT NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT pk_route_configuration_versions PRIMARY KEY(id),
 CONSTRAINT uk_route_configuration_versions_sequence UNIQUE(organization_id,route_id,version_number),
 CONSTRAINT fk_route_configuration_versions_organization FOREIGN KEY(organization_id) REFERENCES organizations(id) ON DELETE RESTRICT,
 CONSTRAINT ck_route_configuration_versions_number CHECK(version_number > 0),
 CONSTRAINT ck_route_configuration_versions_change CHECK(change_type IN ('CREATED','UPDATED','ACTIVATED','DEACTIVATED','DELETED')),
 INDEX ix_route_versions_route(organization_id,route_id,version_number)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE control_plane_audit_records (
 id BIGINT NOT NULL AUTO_INCREMENT, organization_id BIGINT NULL, actor VARCHAR(150) NOT NULL,
 action VARCHAR(64) NOT NULL, resource_type VARCHAR(64) NOT NULL, resource_id VARCHAR(128) NULL,
 correlation_id VARCHAR(128) NULL, duration_ms BIGINT NULL, result VARCHAR(16) NOT NULL,
 details JSON NULL, created_at DATETIME(6) NOT NULL,
 CONSTRAINT pk_control_plane_audit_records PRIMARY KEY(id),
 CONSTRAINT ck_control_plane_audit_duration CHECK(duration_ms IS NULL OR duration_ms >= 0),
 CONSTRAINT ck_control_plane_audit_result CHECK(result IN ('SUCCESS','FAILURE')),
 CONSTRAINT fk_control_plane_audit_organization FOREIGN KEY(organization_id) REFERENCES organizations(id) ON DELETE RESTRICT,
 INDEX ix_audit_org_created(organization_id,created_at), INDEX ix_audit_resource(resource_type,resource_id,created_at), INDEX ix_audit_correlation(correlation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
