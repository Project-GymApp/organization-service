-- Self sign-up support (spec 010).
--
-- 1. A gym created by Platform Subscription's sign-up carries the idempotency key
--    of that sign-up, so a repeated create replays and a different sign-up for
--    the same short code is refused (C27).
-- 2. Suspension has causes. A gym is SUSPENDED while any cause is open, so lifting
--    one cause (a restored subscription) never lifts another (an operator's).
--    A cause is closed, never deleted: opened_at and closed_at are the record.
--
-- Like `tenants`, deliberately not row-level-security scoped: it is read and
-- written by the operator and service surfaces before any tenant context exists.

ALTER TABLE tenants ADD COLUMN provision_key varchar(100);
CREATE UNIQUE INDEX tenants_provision_key ON tenants (provision_key) WHERE provision_key IS NOT NULL;

CREATE TABLE tenant_suspensions (
    id         uuid        PRIMARY KEY,
    tenant_id  uuid        NOT NULL REFERENCES tenants (id),
    cause      varchar(20) NOT NULL CHECK (cause IN ('OPERATOR', 'SUBSCRIPTION')),
    opened_at  timestamptz NOT NULL,
    closed_at  timestamptz
);

-- At most one open row per gym and cause.
CREATE UNIQUE INDEX tenant_suspensions_open ON tenant_suspensions (tenant_id, cause) WHERE closed_at IS NULL;

-- Every gym already suspended was suspended by an operator.
INSERT INTO tenant_suspensions (id, tenant_id, cause, opened_at)
SELECT gen_random_uuid(), id, 'OPERATOR', updated_at FROM tenants WHERE status = 'SUSPENDED';

GRANT SELECT, INSERT, UPDATE ON tenant_suspensions TO ${appRole};
