package com.virtue.organization.domain.tenant;

import com.virtue.organization.domain.DomainException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The authority for a gym's existence across Virtue; no other service stores one. */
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

    @Column(name = "owner_user_id")
    private UUID ownerUserId;

    /** The sign-up that created this gym, when one did: a repeated create on it replays. */
    @Column(name = "provision_key")
    private String provisionKey;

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

    public static Tenant provision(Slug slug, String name, String email, String phone, String provisionKey) {
        Tenant tenant = provision(slug, name, email, phone);
        tenant.provisionKey = provisionKey;
        return tenant;
    }

    /** Confirmation happens in the caller and is never repeated, so history stays fixed. */
    public void assignOwner(UUID userId) {
        this.ownerUserId = userId;
        if (provisioningState == ProvisioningState.SUBSCRIBED
                || provisioningState == ProvisioningState.TENANT_CREATED) {
            this.provisioningState = ProvisioningState.OWNER_ASSIGNED;
        }
        touch();
    }

    /** The database enforces this too; refusing here gives a clearer failure. */
    public void completeProvisioning() {
        if (provisioningState == ProvisioningState.COMPLETE) {
            return;
        }
        if (ownerUserId == null) {
            throw DomainException.ruleViolated(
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
            throw DomainException.ruleViolated("An incompletely provisioned tenant cannot be activated.");
        }
        this.status = TenantStatus.ACTIVE;
        touch();
    }

    /** @return the names of the fields that changed - never their values */
    public List<String> updateIdentity(String name, String logoKey, String email, String phone) {
        List<String> changed = new ArrayList<>();
        if (name != null && !name.equals(this.name)) {
            this.name = name;
            changed.add("name");
        }
        if (logoKey != null && !logoKey.equals(this.logoKey)) {
            this.logoKey = logoKey;
            changed.add("logoKey");
        }
        if (email != null && !email.equals(this.email)) {
            this.email = email;
            changed.add("email");
        }
        if (phone != null && !phone.equals(this.phone)) {
            this.phone = phone;
            changed.add("phone");
        }
        if (!changed.isEmpty()) {
            touch();
        }
        return changed;
    }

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

    public String getProvisionKey() {
        return provisionKey;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
