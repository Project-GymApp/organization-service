-- Branches: tenant-scoped, and therefore carrying its row-level security policy
-- IN THIS SAME FILE.
--
-- Table and policy are never split across migrations. A tenant-scoped table that
-- exists without its policy is a cross-tenant leak, and splitting them makes that
-- state representable. This is the pattern every later Virtue service copies
-- (spec FR-080).

CREATE TABLE branches (
    id               uuid         PRIMARY KEY,
    tenant_id        uuid         NOT NULL,
    name             varchar(200) NOT NULL,
    address          varchar(300),
    city             varchar(120),
    email            varchar(320),
    phone            varchar(40),
    capacity         integer,
    status           varchar(20)  NOT NULL,
    manager_staff_id uuid,
    created_at       timestamptz  NOT NULL,
    updated_at       timestamptz  NOT NULL,

    CONSTRAINT branches_status_check CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT branches_capacity_check CHECK (capacity IS NULL OR capacity >= 0)
);

-- Unique within a tenant, unconstrained across tenants: two gyms may both have a
-- "Sede Norte" (spec FR-021). Case-insensitive, for the same reason as the slug.
CREATE UNIQUE INDEX branches_tenant_name_key ON branches (tenant_id, lower(name));

CREATE INDEX branches_tenant_status_idx ON branches (tenant_id, status);

-- ---------------------------------------------------------------------------
-- Row-level security
--
-- FORCE makes the policy apply even to the table owner, so connecting as the
-- wrong role is not silently fatal. current_setting(..., true) returns NULL when
-- unset, so the comparison matches no row: reads return NOTHING rather than
-- everything, and WITH CHECK stops a write planting a row in another tenant.
-- ---------------------------------------------------------------------------
ALTER TABLE branches ENABLE ROW LEVEL SECURITY;
ALTER TABLE branches FORCE  ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON branches
    USING      (tenant_id = current_setting('virtue.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('virtue.tenant_id', true)::uuid);
