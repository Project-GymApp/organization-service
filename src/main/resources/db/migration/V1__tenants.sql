-- Tenants: the registry itself, deliberately NOT row-level-security scoped.
--
-- Every other tenant-scoped table carries an RLS policy. This one cannot:
--   * the operator surface reads and writes it before any tenant context exists;
--   * the tenant-facing surface reaches only the caller's own row, by the id
--     carried in the verified token.
-- See specs/002 data-model.md.

CREATE TABLE tenants (
    id                 uuid         PRIMARY KEY,
    slug               varchar(40)  NOT NULL,
    name               varchar(200) NOT NULL,
    logo_key           varchar(500),
    email              varchar(320),
    phone              varchar(40),
    status             varchar(20)  NOT NULL,
    provisioning_state varchar(30)  NOT NULL,
    owner_user_id      uuid,
    created_at         timestamptz  NOT NULL,
    updated_at         timestamptz  NOT NULL,

    CONSTRAINT tenants_status_check
        CHECK (status IN ('PROVISIONING', 'ACTIVE', 'SUSPENDED')),
    CONSTRAINT tenants_provisioning_state_check
        CHECK (provisioning_state IN ('TENANT_CREATED', 'SUBSCRIBED', 'OWNER_ASSIGNED', 'COMPLETE')),
    -- A tenant is only usable once provisioning is complete (spec FR-007).
    CONSTRAINT tenants_complete_requires_owner
        CHECK (provisioning_state <> 'COMPLETE' OR owner_user_id IS NOT NULL)
);

-- Short code: unique across the whole platform and compared case-insensitively,
-- so 'NorthGym' and 'northgym' cannot both exist (spec FR-002a, FR-002c).
CREATE UNIQUE INDEX tenants_slug_key ON tenants (lower(slug));
