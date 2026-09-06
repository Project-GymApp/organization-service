-- The restricted application role.
--
-- Row-level security is only unbypassable when the connecting role is:
--   * NOT the table owner  (FORCE covers this, but defence in depth),
--   * NOT a superuser,
--   * WITHOUT the BYPASSRLS attribute.
-- Granting BYPASSRLS to this role at any point silently removes every isolation
-- guarantee in the service. It must never be granted.
--
-- No DELETE grant is issued on any business table. Constitution VII forbids
-- destroying history; withholding the privilege makes deletion unrepresentable
-- rather than merely discouraged, and a stray delete fails at the database.

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${appRole}') THEN
        EXECUTE format('CREATE ROLE %I LOGIN PASSWORD %L', '${appRole}', '${appPassword}');
    END IF;
END
$$;

-- Explicitly strip the attributes that would defeat the policies, in case the
-- role already existed with them.
ALTER ROLE ${appRole} NOSUPERUSER NOBYPASSRLS NOCREATEDB NOCREATEROLE;

DO $$
BEGIN
    EXECUTE format('GRANT CONNECT ON DATABASE %I TO %I', current_database(), '${appRole}');
END
$$;

GRANT USAGE ON SCHEMA public TO ${appRole};

GRANT SELECT, INSERT, UPDATE ON tenants        TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON branches       TO ${appRole};
GRANT SELECT, INSERT, UPDATE ON configurations TO ${appRole};

-- The outbox is the one table the application may clear: the relay marks rows
-- published by UPDATE, and a future retention job prunes them. Still no DELETE
-- on business data.
GRANT SELECT, INSERT, UPDATE ON outbox TO ${appRole};

-- Flyway's own history table, so the application can report schema state.
GRANT SELECT ON flyway_schema_history TO ${appRole};
