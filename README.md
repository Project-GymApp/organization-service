# Organization Service

Owns the gym as an organization — tenant, branches, configuration — and is the
authority for tenant existence across Virtue.

Specification: `specs/002-organization-service` in the Virtue SaaS repository.
Architecture reference: `specs/001-microservices-architecture`.

## Running it

```bash
./mvnw spring-boot:run
```

Spring Boot's Docker Compose support starts PostgreSQL and RabbitMQ from
`compose.yaml`. Flyway creates each tenant-scoped table together with its
row-level security policy.

## Two ports

| Port | Serves | Authentication |
|------|--------|----------------|
| 8081 | `/api/v1` (staff), `/internal/v1/branches`, `/internal/v1/configuration` (C5, C6) | Staff session token, verified locally |
| 8081 | `/internal/v1/tenants/**` (C7, C7a, C18) | Service token from Auth for `organization` with the contract's scope (001 C21), verified locally |
| 8081 | `/public/v1/gyms/{slug}/page` and `/page/head` (017: a gym's page, and its title and tags for the edge) | None. Limited per source; a page that is off and a code nobody has answer the same 404 |
| 8081 | `GET /internal/v1/tenants/by-slug/{slug}/page` (C37, 017) | Service token with `organization:public-page` |
| 8081 | `GET /internal/v1/branches` (C23, 009: every branch, by name, for Reporting) | Service token with `organization:branches-list` and `X-Virtue-Tenant-Id` |
| 9081 | `/operator/v1` — finding gyms, suspending and lifting (015) | An operator's token from Virtue's console, verified locally; or the server's static credential, never both |
| 9081 | `/operator/v1` — provisioning | The server's static credential only |

**Service tokens (001 C21).** The two kinds of token are never interchangeable: a
session is refused on a tenant contract, a service token everywhere else. This
service also *presents* one on its C4 call to People, obtained from Auth with
client credentials and a `private_key_jwt` assertion signed by its own key
(`client/ServiceCredentials.java`, Spring Security's client). Configure
`SERVICE_KEY_ID`, `SERVICE_PRIVATE_KEY` (base64 PKCS#8, RSA 3072+) and
`AUTH_TOKEN_URI`, and give Auth the public half as
`AUTH_SERVICE_CLIENTS_DIR/organization.<key-id>.pem`. Without a key the service
still starts; owner and manager assignment are refused, as if People were down.

**The operator port must never be published.** It is a separate port precisely so
that "not publicly exposed" is an infrastructure decision rather than a
configuration one. Only the console's origin forwards to it, and only `/operator/v1/`,
without any `X-Operator-Credential` a browser sends. It refuses staff, client and
service tokens, whatever they grant.

Suspending needs a reason, and the record keeps it with who suspended and who lifted.
Neither reaches the gym: its events say `VIRTUE`. Lifting removes only Virtue's own
suspension; a gym whose subscription is cancelled stays closed.

**A gym's page (017).** Off until the gym turns it on with `PUT /api/v1/tenant/page`, which needs
`tenant.update`. `PUBLIC_READS_PER_SOURCE_HOUR` (600) limits the reads of one address; an
address a request forwards is believed only from `TRUSTED_PROXIES`.

## Two database roles, and why it matters

| Role | Rights | Used by |
|------|--------|---------|
| `virtue_organization_owner` | Owns the tables; runs migrations | Flyway only |
| `virtue_organization_app` | `SELECT`/`INSERT`/`UPDATE`; **not** owner, **not** superuser, **no** `BYPASSRLS`, **no** `DELETE` | The application |

**Never grant `BYPASSRLS` to the application role.** Doing so silently removes
every tenant isolation guarantee in the service and breaks no functional test —
which is why `DatabaseRoleTest` asserts it is absent.

`DELETE` is withheld on business tables rather than merely discouraged, so a
stray delete fails at the database. Business history is archived or deactivated,
never destroyed.

### Rotating the application role's password

The migration creates the role only if it does not exist, and never resets an
existing role's password — a migration must not overwrite a production
credential. The placeholder therefore applies on first creation only; rotate it
with `ALTER ROLE` outside the migration.

## Tenant isolation

Enforced by PostgreSQL row-level security, not by application code. The scope is
published by `TenantScopedDataSource` when a transaction begins, from the tenant
claim in the verified token.

Two consequences worth knowing:

- **Reading tenant data requires a transaction.** Outside one no scope is
  published, the policies match no row, and reads return nothing. That is the
  fail-closed direction.
- **The tenant must be established before the transaction begins.** The filter
  chain guarantees it in production. If it is ever violated the result is an
  empty read, never another tenant's data.

## Tests

```bash
./mvnw verify
```

The build fails on any isolation, contract or architecture failure. These are
constitutional requirements, not warnings.

### If Testcontainers cannot reach your Docker

Docker Desktop 29 on Windows proxies its named pipes through an endpoint that
answers docker-java with HTTP 400, so Testcontainers cannot start containers.
Start a database yourself and point the tests at it:

```bash
docker run -d --name virtue-test-db -e POSTGRES_DB=organization -e POSTGRES_USER=virtue_organization_owner -e POSTGRES_PASSWORD=owner_password -p 55433:5432 postgres:17-alpine
```

```bash
TEST_DB_URL=jdbc:postgresql://localhost:55433/organization ./mvnw verify
```

## The isolation pattern

[docs/isolation-pattern.md](docs/isolation-pattern.md) records the five pieces
and the six tests, for the next service to copy rather than rediscover.

## Reasons the code does not show

The code carries no comments (constitution, Principle X). What a change here could break without noticing:

- **`SET LOCAL` is applied just before a statement is created** (`TenantScopedDataSource`). Spring calls `setAutoCommit(false)` only when the connection is not already in that state, so hooking that alone leaves some transactions without a scope.
- **`TenantScope` is only for provisioning and for an operator reading one gym's settings,** which begin with no tenant. Everything else takes its scope from the verified token and must not call it.
- **The tenant and the actor come only from the verified token.** A value in a path, query or body could be forged, and so could the activity trail.
- **The operator credential is compared in constant time.**
- **The outbox drain leaves out rows that used up their attempts.** A full batch of them would stop every newer event.
- **Provisioning has no rollback.** An interrupted one leaves an unusable gym and a retry resumes it.
- **`GET /tenant/context` and `GET /page-gym` ask for no permission:** any session of the gym, staff's or client's,
  reads them, so a gym cannot break its own screens by removing one. `page-gym` is the public page's body, whether
  the page is on or off; it holds nothing the page would not show.
- **Internal error messages are logged and never returned:** they can reveal the schema or a tenant.

## Not built yet

- **Provisioning cannot reach `COMPLETE`** — it needs an owner, People creates
  people, and People is feature 003. The assign-owner operation is implemented
  and returns 503 until then, which is the specified behaviour.
- **Sign-in cannot be demonstrated end to end** — Auth issues tokens and is
  feature 004. This service only verifies them; tests mint their own with a
  throwaway key pair. When Auth ships, set `virtue.security.jwt.jwks-uri` and no
  code changes.
