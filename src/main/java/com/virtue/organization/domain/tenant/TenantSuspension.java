package com.virtue.organization.domain.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "tenant_suspensions")
public class TenantSuspension {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private SuspensionCause cause;

    @Column(name = "opened_at", nullable = false, updatable = false)
    private Instant openedAt;

    @Column(updatable = false)
    private String reason;

    @Column(name = "opened_by_operator_id", updatable = false)
    private UUID openedByOperatorId;

    @Column(name = "closed_at")
    private Instant closedAt;

    @Column(name = "closed_by_operator_id")
    private UUID closedByOperatorId;

    protected TenantSuspension() {
    }

    public static TenantSuspension open(UUID tenantId, SuspensionCause cause, String reason, UUID operator) {
        TenantSuspension s = new TenantSuspension();
        s.id = UUID.randomUUID();
        s.tenantId = tenantId;
        s.cause = cause;
        s.openedAt = Instant.now();
        s.reason = reason;
        s.openedByOperatorId = operator;
        return s;
    }

    public void close(UUID operator) {
        this.closedAt = Instant.now();
        this.closedByOperatorId = operator;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public SuspensionCause getCause() {
        return cause;
    }

    public Instant getOpenedAt() {
        return openedAt;
    }

    public String getReason() {
        return reason;
    }

    public UUID getOpenedByOperatorId() {
        return openedByOperatorId;
    }

    public Instant getClosedAt() {
        return closedAt;
    }

    public UUID getClosedByOperatorId() {
        return closedByOperatorId;
    }
}
