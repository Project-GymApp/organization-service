-- Make the policies treat a blank tenant setting as no tenant.
--
-- After a transaction that used SET LOCAL, PostgreSQL reverts a custom setting
-- to its session value, which for a setting never assigned at session level is
-- the empty string rather than NULL. A pooled connection therefore carries
-- 'virtue.tenant_id' = '' into whatever borrows it next.
--
-- The original policy cast that directly to uuid, so an unscoped query on a
-- reused connection raised "invalid input syntax for type uuid" instead of
-- returning nothing. Still fail-closed - no data escaped - but an error is a
-- worse failure mode than an empty result, and it would surface as a confusing
-- 500 rather than as an empty list.
--
-- NULLIF turns the blank back into NULL, which matches no row. Same guarantee,
-- quieter failure.

DROP POLICY tenant_isolation ON branches;
CREATE POLICY tenant_isolation ON branches
    USING      (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid);

DROP POLICY tenant_isolation ON configurations;
CREATE POLICY tenant_isolation ON configurations
    USING      (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid);
