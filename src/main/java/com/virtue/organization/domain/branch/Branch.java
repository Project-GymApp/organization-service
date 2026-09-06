package com.virtue.organization.domain.branch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "branches")
public class Branch {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(nullable = false)
    private String name;

    private String address;

    private String city;

    private String email;

    private String phone;

    private Integer capacity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BranchStatus status;

    @Column(name = "manager_staff_id")
    private UUID managerStaffId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Branch() {
    }

    public static Branch open(UUID tenantId, String name, String address, String city,
            String email, String phone, Integer capacity) {
        Branch branch = new Branch();
        branch.id = UUID.randomUUID();
        branch.tenantId = tenantId;
        branch.name = name;
        branch.address = address;
        branch.city = city;
        branch.email = email;
        branch.phone = phone;
        branch.capacity = capacity;
        branch.status = BranchStatus.ACTIVE;
        branch.createdAt = Instant.now();
        branch.updatedAt = branch.createdAt;
        return branch;
    }

    public void update(String name, String address, String city, String email, String phone,
            Integer capacity) {
        if (name != null) {
            this.name = name;
        }
        if (address != null) {
            this.address = address;
        }
        if (city != null) {
            this.city = city;
        }
        if (email != null) {
            this.email = email;
        }
        if (phone != null) {
            this.phone = phone;
        }
        if (capacity != null) {
            this.capacity = capacity;
        }
        touch();
    }

    /**
     * Always succeeds. Clients and staff still naming this branch keep the
     * assignment; what that means is decided when People is specified.
     */
    public void deactivate() {
        this.status = BranchStatus.INACTIVE;
        touch();
    }

    public void reactivate() {
        this.status = BranchStatus.ACTIVE;
        touch();
    }

    /** Confirmation happens in the caller and is never repeated, so history stays fixed. */
    public void assignManager(UUID staffId) {
        this.managerStaffId = staffId;
        touch();
    }

    public boolean isActive() {
        return status == BranchStatus.ACTIVE;
    }

    private void touch() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getName() {
        return name;
    }

    public String getAddress() {
        return address;
    }

    public String getCity() {
        return city;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public Integer getCapacity() {
        return capacity;
    }

    public BranchStatus getStatus() {
        return status;
    }

    public UUID getManagerStaffId() {
        return managerStaffId;
    }
}
