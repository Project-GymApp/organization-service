-- Configuration: exactly one per tenant (spec FR-030). Tenant-scoped, so its
-- row-level security policy lives in this same file.

CREATE TABLE configurations (
    id             uuid          PRIMARY KEY,
    tenant_id      uuid          NOT NULL UNIQUE,
    currency       char(3)       NOT NULL,
    timezone       varchar(64)   NOT NULL,
    enrollment_fee numeric(12,2) NOT NULL,
    branding       jsonb         NOT NULL DEFAULT '{}'::jsonb,
    preferences    jsonb         NOT NULL DEFAULT '{}'::jsonb,
    created_at     timestamptz   NOT NULL,
    updated_at     timestamptz   NOT NULL,

    CONSTRAINT configurations_enrollment_fee_check CHECK (enrollment_fee >= 0)
);

ALTER TABLE configurations ENABLE ROW LEVEL SECURITY;
ALTER TABLE configurations FORCE  ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON configurations
    USING      (tenant_id = current_setting('virtue.tenant_id', true)::uuid)
    WITH CHECK (tenant_id = current_setting('virtue.tenant_id', true)::uuid);
