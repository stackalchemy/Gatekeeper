# Initial Platform Administrator Provisioning

The application does not create an administrator automatically. No username, password, hash, or bootstrap secret is stored in source. Initialize one administrator manually after applying the current Flyway migrations (V1 through V3).

## 1. Generate a BCrypt hash

Use Spring Security’s `BCryptPasswordEncoder` at strength 12, matching the running API service. Run this in a trusted interactive Java/JShell session with the project’s Spring Security Crypto dependency on the classpath. Do not type a password into a command argument, shell history, source file, or ticket.

```java
var encoder = new org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder(12);
char[] passwordChars = System.console().readPassword("Initial platform admin password: ");
String bcryptHash = encoder.encode(new String(passwordChars));
java.util.Arrays.fill(passwordChars, '\0');
System.out.println(bcryptHash);
```

Copy the resulting BCrypt string directly into a private interactive MySQL session. Do not save it in the project, a migration, a checked-in script, or a shell command. The plaintext is used only in process memory and is never inserted into MySQL.

## 2. Insert only if no platform administrator exists

Connect to the intended GateKeeper management database using a restricted operator account over a protected channel. Use a single MySQL session. Replace the two clearly marked session values locally; do not commit or share them.

```sql
SELECT GET_LOCK('gatekeeper.initial-platform-admin', 30) AS lock_acquired;
-- Continue only when lock_acquired = 1.

SET @initial_admin_username = 'REPLACE_LOCALLY';
SET @initial_admin_bcrypt_hash = 'REPLACE_LOCALLY_WITH_BCRYPT_OUTPUT';

SELECT COUNT(*) AS existing_platform_admins
FROM management_users u
JOIN management_roles r ON r.id = u.role_id
WHERE r.code = 'PLATFORM_ADMIN' AND u.organization_id IS NULL;
-- If the count is nonzero, do not insert. Release the lock and use the API to provision further admins.

INSERT INTO management_users
    (organization_id, role_id, username, password_hash, enabled, created_at, updated_at)
SELECT NULL, r.id, @initial_admin_username, @initial_admin_bcrypt_hash, TRUE, UTC_TIMESTAMP(6), UTC_TIMESTAMP(6)
FROM management_roles r
WHERE r.code = 'PLATFORM_ADMIN'
  AND NOT EXISTS (
      SELECT 1
      FROM management_users existing_user
      JOIN management_roles existing_role ON existing_role.id = existing_user.role_id
      WHERE existing_role.code = 'PLATFORM_ADMIN' AND existing_user.organization_id IS NULL
  );

SELECT ROW_COUNT() AS inserted_admin; -- 1 means inserted; 0 means an admin already existed.
SELECT RELEASE_LOCK('gatekeeper.initial-platform-admin');
```

Verify the inserted account by username, role code, `organization_id IS NULL`, and `enabled = TRUE`. The stored value must begin with a BCrypt prefix such as `$2a$`, `$2b$`, or `$2y$`; never query or display it in application logs. Clear session variables and close the operator session. Keep the database backup/audit process appropriate for administrative changes.

The named MySQL advisory lock serializes this one-time procedure across operators. A repeat after successful initialization inserts zero rows and reports the existing administrator rather than replacing credentials.
