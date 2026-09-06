-- Transactional outbox. Written in the same transaction as the business change,
-- so an event cannot be lost once that change has committed (spec FR-062), and
-- publishing can never fail the business operation (spec FR-063).
--
-- Deliberately NOT row-level-security scoped: the relay is a system actor with
-- no tenant context. It is written only by this service's own transactions,
-- never by a request handler reaching it directly.

CREATE TABLE outbox (
    id           uuid         PRIMARY KEY,
    tenant_id    uuid,
    event_type   varchar(100) NOT NULL,
    payload      jsonb        NOT NULL,
    occurred_at  timestamptz  NOT NULL,
    published_at timestamptz,
    attempts     integer      NOT NULL DEFAULT 0
);

-- The relay drains unpublished rows in occurrence order; a partial index keeps
-- that scan proportional to the backlog rather than to the table.
CREATE INDEX outbox_unpublished_idx ON outbox (occurred_at)
    WHERE published_at IS NULL;
