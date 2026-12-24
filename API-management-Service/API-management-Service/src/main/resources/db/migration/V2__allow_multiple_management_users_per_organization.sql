-- An organization may have multiple tenant administrators.
-- Tenant membership remains enforced by organization_id and role validation.
ALTER TABLE management_users
    DROP INDEX uk_management_users_organization;
