package com.virtue.organization.domain.tenant;

import com.virtue.organization.api.error.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

/**
 * A gym on the platform, and the authority for its existence across all of
 * Virtue (spec FR-001). No other service stores a tenant record; they carry the
 * identifier as an opaque scope value.
 */
@Entity
@Table(name = "tenants")
public class Tenant {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String slug;

    @Column(nullable = false)
    private String name;

    @Column(name = "logo_key")
    private String logoKey;

    private String email;

    private String phone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TenantStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "provisioning_state", nullable = false)
    private ProvisioningState provisioningState;

    /** Cross-service reference into People. No constraint, validated once at assignment. */
    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Tenant() {
    }

    public static Tenant provision(Slug slug, String name, String email, String phone) {
        Tenant tenant = new Tenant();
        tenant.id = UUID.randomUUID();
        tenant.slug = slug.value();
        tenant.name = name;
        tenant.email = email;
        tenant.phone = phone;
        tenant.status = TenantStatus.PROVISIONING;
        tenant.provisioningState = ProvisioningState.TENANT_CREATED;
        tenant.createdAt = Instant.now();
        tenant.updatedAt = tenant.createdAt;
        return tenant;
    }

    /**
     * Records the owner. The caller has already confirmed with People that the
     * person exists, is active and is staff of this tenant (spec FR-004); that
     * confirmation is never repeated afterwards, so a later deactivation does not
     * rewrite history.
     */
    public void assignOwner(UUID userId) {
        this.ownerUserId = userId;
        if (provisioningState == ProvisioningState.SUBSCRIBED
                || provisioningState == ProvisioningState.TENANT_CREATED) {
            this.provisioningState = ProvisioningState.OWNER_ASSIGNED;
        }
        touch();
    }

    /** Marks the subscription step done. Idempotent, so a retry is harmless. */
    public void markSubscribed() {
        if (provisioningState == ProvisioningState.TENANT_CREATED) {
            this.provisioningState = ProvisioningState.SUBSCRIBED;
            touch();
        }
    }

    /**
     * Finishes provisioning, making the tenant usable.
     *
     * @throws ApiException if no owner has been assigned — the database enforces
     *     this too, but a clear refusal beats a constraint violation
     */
    public void completeProvisioning() {
        if (provisioningState == ProvisioningState.COMPLETE) {
            return;
        }
        if (ownerUserId == null) {
            throw ApiException.ruleViolated(
                    "Provisioning cannot complete until an owner has been assigned.");
        }
        this.provisioningState = ProvisioningState.COMPLETE;
        this.status = TenantStatus.ACTIVE;
        touch();
    }

    public void suspend() {
        this.status = TenantStatus.SUSPENDED;
        touch();
    }

    public void reactivate() {
        if (provisioningState != ProvisioningState.COMPLETE) {
            throw ApiException.ruleViolated("An incompletely provisioned tenant cannot be activated.");
        }
        this.status = TenantStatus.ACTIVE;
        touch();
    }

    public void updateIdentity(String name, String logoKey, String email, String phone) {
        if (name != null) {
            this.name = name;
        }
        if (logoKey != null) {
            this.logoKey = logoKey;
        }
        if (email != null) {
            this.email = email;
        }
        if (phone != null) {
            this.phone = phone;
        }
        touch();
    }

    /** Usable means provisioned and not suspended (spec FR-007). */
    public boolean isUsable() {
        return provisioningState == ProvisioningState.COMPLETE && status == TenantStatus.ACTIVE;
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public String getSlug() {
        return slug;
    }

    public String getName() {
        return name;
    }

    public String getLogoKey() {
        return logoKey;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public TenantStatus getStatus() {
        return status;
    }

    public ProvisioningState getProvisioningState() {
        return provisioningState;
    }

    public UUID getOwnerUserId() {
        return ownerUserId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
