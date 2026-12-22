CREATE TABLE gym_pages (
    tenant_id   uuid        PRIMARY KEY REFERENCES tenants (id),
    published   boolean     NOT NULL DEFAULT false,
    description varchar(500),
    whatsapp    varchar(16),
    created_at  timestamptz NOT NULL,
    updated_at  timestamptz NOT NULL,

    CONSTRAINT gym_pages_whatsapp_check CHECK (whatsapp ~ '^\+[1-9][0-9]{7,14}$')
);

ALTER TABLE gym_pages ENABLE ROW LEVEL SECURITY;
ALTER TABLE gym_pages FORCE  ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON gym_pages
    USING      (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE ON gym_pages TO ${appRole};
