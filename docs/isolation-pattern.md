# Tenant isolation: the pattern every Virtue service copies

The Organization Service was built first to establish this on the smallest
surface in the platform. Copy it rather than reinventing it — each piece below
exists because its absence was a working, silent defect at some point during this
service's construction.

## The guarantee

Data read without a tenant context returns **nothing**, not everything. The
mechanism is the database, not application code, so it survives a native query, a
migration script and an ad-hoc `psql` session.

## The five pieces

### 1. Table and policy in one migration

```sql
CREATE TABLE branches (
    id        uuid PRIMARY KEY,
    tenant_id uuid NOT NULL,
    ...
);

ALTER TABLE branches ENABLE ROW LEVEL SECURITY;
ALTER TABLE branches FORCE  ROW LEVEL SECURITY;

CREATE POLICY tenant_isolation ON branches
    USING      (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid)
    WITH CHECK (tenant_id = NULLIF(current_setting('virtue.tenant_id', true), '')::uuid);
```

Never split these across migrations. A tenant-scoped table without its policy is
a leak, and splitting them makes that state representable.

- `FORCE` applies the policy to the table owner too, so connecting as the wrong
  role is not silently fatal.
- `WITH CHECK` is what stops one tenant *writing* a row into another. A
  `USING`-only policy protects reads and leaves writes open.
- `NULLIF(..., '')` matters more than it looks. After a transaction that used
  `SET LOCAL`, PostgreSQL reverts a custom setting to the empty string rather
  than null, so a pooled connection carries `''` into whatever borrows it next.
  Without `NULLIF` the cast raises `invalid input syntax for type uuid` and an
  unscoped read becomes a confusing 500 instead of an empty list.

### 2. A restricted application role

| Role | Rights |
|------|--------|
| owner | Owns the tables, runs migrations. Flyway only |
| app | `SELECT`/`INSERT`/`UPDATE`. **Not** owner, **not** superuser, **no** `BYPASSRLS`, **no** `DELETE` |

**Granting `BYPASSRLS` to the application role removes every isolation guarantee
in the service and breaks no functional test.** That is why `DatabaseRoleTest`
asserts its absence — nothing else would notice.

Withholding `DELETE` makes Constitution VII structural: a stray delete fails at
the database rather than succeeding quietly.

### 3. One decorated datasource, never a per-repository filter

`TenantScopedDataSource` proxies each connection and issues
`set_config('virtue.tenant_id', ?, true)` **before the first statement of a
transaction**.

Two things that look like details and are not:

- **Not at `getConnection()`.** `SET LOCAL` binds to the current transaction, and
  Spring acquires the connection *before* calling `setAutoCommit(false)`. Setting
  it at acquisition runs in a throwaway implicit transaction and leaves every
  query unscoped — silently, because unscoped reads return nothing and look like
  missing data.
- **Not on `setAutoCommit(false)` either.** Spring calls that only when the
  connection is not already in that state, so hooking it alone leaves read-only
  transactions unscoped. Apply lazily, just before a statement is created, and
  reset when the transaction ends.

Pair it with `spring.datasource.hikari.auto-commit: false` and
`hibernate.connection.provider_disables_autocommit: true`, so every connection is
handed out inside a transaction.

A per-repository filter is one forgotten call away from a leak. A decorated
datasource either wraps every connection or the application does not start.

### 4. Tenant from the verified token, and nowhere else

Establish it in a filter anchored **after** `BearerTokenAuthenticationFilter`.

Anchoring after `UsernamePasswordAuthenticationFilter` — which a resource server
chain does not contain — puts the filter before the token is verified, and the
tenant is never established for any request. Every tenant-scoped read then
returns nothing, and every endpoint answers 404 for data that exists.

A missing or malformed claim leaves the context unset. Refuse; never guess which
tenant was meant.

### 5. Provisioning adopts the tenant it creates

Operator work carries no tenant context — provisioning happens before a tenant
can be authenticated against. But it then writes tenant-scoped rows, which the
policy rejects.

`TenantScope.adopt(tenantId)` establishes the scope part-way through the
transaction, once the tenant exists. Only provisioning needs it.

## The tests that make it real

Copy these too. Each catches something no functional test would.

| Test | What it catches |
|------|-----------------|
| `RlsDirectTest` | Queries as the app role over raw JDBC, bypassing Spring entirely. If isolation depended on application code this would return data |
| `RlsWriteGuardTest` | Cross-tenant `INSERT` and `UPDATE`. A read-only policy passes every read test and still lets one tenant plant rows in another |
| `RlsNativeQueryTest` | A native query through the ORM. This is the difference that ruled out application-layer filtering |
| `SchemaAuditTest` | Every tenant-scoped table has `ENABLE` **and** `FORCE`. Catches a future table added without a policy — which would work perfectly in every functional test |
| `DatabaseRoleTest` | The app role is powerless. Catches a `BYPASSRLS` grant, which nothing else would |
| `CrossTenantSuite` | Every operation, attempted against another tenant, must return **404 — never 403**, which would itself disclose that the record exists |

### The control that suite needs

Every assertion in `CrossTenantSuite` is that an operation *fails*. When the
tenant filter was misanchored and no tenant was ever established, every operation
failed for that reason and **the suite passed while proving nothing**.

It now asserts the acting gym *can* reach its own branch. Without that control,
"nothing works" is indistinguishable from "isolation works". Do not omit it.

## Sharp edge worth knowing

Reading tenant data requires a transaction. Outside one no scope is published and
reads return nothing. Service methods are `@Transactional`, so production is
fine — but a test calling a repository directly will see an empty result and it
looks like missing data rather than a missing transaction.

## Testing without Testcontainers

Testcontainers cannot negotiate with Docker Desktop 29 on Windows; it proxies both
named pipes through an endpoint that answers docker-java with HTTP 400. The test
base accepts `TEST_DB_URL` and starts no container:

```bash
docker run -d --name virtue-test-db -e POSTGRES_DB=organization -e POSTGRES_USER=virtue_organization_owner -e POSTGRES_PASSWORD=owner_password -p 55433:5432 postgres:17-alpine
```

```bash
TEST_DB_URL=jdbc:postgresql://localhost:55433/organization ./mvnw verify
```

What is under test is PostgreSQL's behaviour, not Testcontainers'.
