-- 015: an operator suspends a gym with a reason, and the record names both.

ALTER TABLE tenant_suspensions ADD COLUMN reason varchar(500);
-- Auth's ids, with no foreign key. Null: done from the server, or cause SUBSCRIPTION.
ALTER TABLE tenant_suspensions ADD COLUMN opened_by_operator_id uuid;
ALTER TABLE tenant_suspensions ADD COLUMN closed_by_operator_id uuid;

-- A suspension can be closed and nothing else: neither its reason nor who opened
-- it can be rewritten, not even by a mistake in the service.
REVOKE UPDATE ON tenant_suspensions FROM ${appRole};
GRANT UPDATE (closed_at, closed_by_operator_id) ON tenant_suspensions TO ${appRole};

-- The console lists gyms newest first, a page at a time.
CREATE INDEX tenants_newest ON tenants (created_at DESC, id DESC);
