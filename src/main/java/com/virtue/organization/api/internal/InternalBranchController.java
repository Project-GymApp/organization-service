package com.virtue.organization.api.internal;

import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contract C5. Callers reject their own write when the branch is not active.
 */
@RestController
@RequestMapping("/internal/v1/branches")
public class InternalBranchController {

    private final BranchService branches;

    public InternalBranchController(BranchService branches) {
        this.branches = branches;
    }

    /** Deliberately narrower than the tenant-facing shape: consumers need no more. */
    public record BranchSummary(String branchId, String name, String status, String city) {

        static BranchSummary of(Branch branch) {
            return new BranchSummary(branch.getId().toString(), branch.getName(),
                    branch.getStatus().name(), branch.getCity());
        }
    }

    @GetMapping("/{branchId}")
    public BranchSummary get(@PathVariable UUID branchId) {
        return BranchSummary.of(branches.get(branchId));
    }
}
