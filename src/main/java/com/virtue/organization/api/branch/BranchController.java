package com.virtue.organization.api.branch;

import com.virtue.organization.api.paging.Page;
import com.virtue.organization.api.paging.PageRequest;
import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.domain.branch.BranchStatus;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * There is deliberately no delete mapping; branches are deactivated, and the
 * application's database role holds no DELETE grant either.
 */
@RestController
@RequestMapping("/api/v1/branches")
public class BranchController {

    private final BranchService branches;

    public BranchController(BranchService branches) {
        this.branches = branches;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('branches.read')")
    public Page<BranchResponse> list(@RequestParam(required = false) BranchStatus status,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) String cursor) {
        PageRequest page = PageRequest.of(limit, cursor);
        List<Branch> found = branches.list(status, page.after().orElse(null), page.limit());

        boolean hasMore = found.size() > page.limit();
        List<Branch> visible = hasMore ? found.subList(0, page.limit()) : found;
        List<BranchResponse> items = visible.stream().map(BranchResponse::of).toList();

        return hasMore
                ? Page.of(items, PageRequest.encode(visible.getLast().getId()))
                : Page.last(items);
    }

    @GetMapping("/{branchId}")
    @PreAuthorize("hasAuthority('branches.read')")
    public BranchResponse get(@PathVariable UUID branchId) {
        return BranchResponse.of(branches.get(branchId));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('branches.create')")
    public ResponseEntity<BranchResponse> open(@Valid @RequestBody BranchRequests.Open request) {
        Branch branch = branches.open(request.name(), request.address(), request.city(),
                request.email(), request.phone(), request.capacity());
        return ResponseEntity.status(HttpStatus.CREATED).body(BranchResponse.of(branch));
    }

    @PatchMapping("/{branchId}")
    @PreAuthorize("hasAuthority('branches.update')")
    public BranchResponse update(@PathVariable UUID branchId,
            @Valid @RequestBody BranchRequests.Update request) {
        return BranchResponse.of(branches.update(branchId, request.name(), request.address(),
                request.city(), request.email(), request.phone(), request.capacity()));
    }

    @PostMapping("/{branchId}/deactivate")
    @PreAuthorize("hasAuthority('branches.update')")
    public BranchResponse deactivate(@PathVariable UUID branchId) {
        return BranchResponse.of(branches.deactivate(branchId));
    }

    @PostMapping("/{branchId}/reactivate")
    @PreAuthorize("hasAuthority('branches.update')")
    public BranchResponse reactivate(@PathVariable UUID branchId) {
        return BranchResponse.of(branches.reactivate(branchId));
    }

    @PutMapping("/{branchId}/manager")
    @PreAuthorize("hasAuthority('branches.update')")
    public BranchResponse assignManager(@PathVariable UUID branchId,
            @Valid @RequestBody BranchRequests.AssignManager request) {
        return BranchResponse.of(branches.assignManager(branchId, request.staffId()));
    }
}
