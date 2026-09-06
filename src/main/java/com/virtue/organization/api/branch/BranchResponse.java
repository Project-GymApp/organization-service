package com.virtue.organization.api.branch;

import com.virtue.organization.domain.branch.Branch;

public record BranchResponse(
        String branchId,
        String name,
        String address,
        String city,
        String email,
        String phone,
        Integer capacity,
        String status,
        String managerStaffId) {

    public static BranchResponse of(Branch branch) {
        return new BranchResponse(
                branch.getId().toString(),
                branch.getName(),
                branch.getAddress(),
                branch.getCity(),
                branch.getEmail(),
                branch.getPhone(),
                branch.getCapacity(),
                branch.getStatus().name(),
                branch.getManagerStaffId() == null ? null : branch.getManagerStaffId().toString());
    }
}
