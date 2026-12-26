CREATE TABLE api_consumers (
    id BIGINT NOT NULL AUTO_INCREMENT,
    organization_id BIGINT NOT NULL,
    client_id VARCHAR(100) NOT NULL,
    secret_hash VARCHAR(255) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    CONSTRAINT pk_api_consumers PRIMARY KEY (id),
    CONSTRAINT uk_api_consumers_client_id UNIQUE (client_id),
    CONSTRAINT fk_api_consumers_organization FOREIGN KEY (organization_id)
        REFERENCES organizations (id) ON DELETE RESTRICT,
    INDEX ix_api_consumers_organization_enabled (organization_id, enabled)
);
