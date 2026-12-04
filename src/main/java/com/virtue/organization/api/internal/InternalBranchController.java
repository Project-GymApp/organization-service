package com.virtue.organization.api.internal;

import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.api.error.ErrorTypes;
import com.virtue.organization.api.paging.Page;
import com.virtue.organization.api.paging.PageRequest;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contract C5 (one branch, staff session): callers reject their own write when the
 * branch is not active. Contract C23 (009, every branch, service token): Reporting's
 * branch names and the branches report.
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

    /**
     * C23 - every branch of the gym, open and closed, by name. The cursor is an
     * offset: a gym has tens of branches and a report reads them, never edits them.
     */
    @GetMapping
    public Page<BranchSummary> list(@RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor) {
        int size = PageRequest.of(limit, null).limit();
        int offset;
        try {
            offset = cursor == null ? 0 : Integer.parseInt(cursor);
        } catch (NumberFormatException e) {
            offset = -1;
        }
        if (offset < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, ErrorTypes.VALIDATION_FAILED,
                    "Invalid cursor", "The cursor is not valid.");
        }
        List<Branch> all = branches.allByName();
        List<BranchSummary> items = all.stream().skip(offset).limit(size).map(BranchSummary::of).toList();
        return offset + size < all.size()
                ? Page.of(items, String.valueOf(offset + size))
                : Page.last(items);
    }

    @GetMapping("/{branchId}")
    public BranchSummary get(@PathVariable UUID branchId) {
        return BranchSummary.of(branches.get(branchId));
    }
}
