package com.virtue.organization.domain.branch;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.api.error.ErrorTypes;
import com.virtue.organization.api.paging.PageRequest;
import com.virtue.organization.client.people.PeopleClient;
import com.virtue.organization.client.people.StaffSummary;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import com.virtue.organization.security.TenantContext;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class BranchService {

    private final BranchRepository branches;
    private final PeopleClient peopleClient;
    private final OutboxWriter outbox;

    public BranchService(BranchRepository branches, PeopleClient peopleClient, OutboxWriter outbox) {
        this.branches = branches;
        this.peopleClient = peopleClient;
        this.outbox = outbox;
    }

    @Transactional
    public Branch open(String name, String address, String city, String email, String phone,
            Integer capacity) {
        if (branches.existsByNameIgnoringCase(name)) {
            throw nameTaken();
        }
        Branch branch = Branch.open(TenantContext.require(), name, address, city, email, phone,
                capacity);
        branches.save(branch);
        publish("organization.branch.created", branch, Map.of("name", branch.getName()));
        return branch;
    }

    @Transactional
    public Branch update(UUID branchId, String name, String address, String city, String email,
            String phone, Integer capacity) {
        Branch branch = require(branchId);
        if (name != null && branches.existsByNameIgnoringCaseExcluding(name, branchId)) {
            throw nameTaken();
        }
        List<String> changed = branch.update(name, address, city, email, phone, capacity);
        if (!changed.isEmpty()) {
            publish("organization.branch.updated", branch, Map.of("changedFields", changed));
        }
        return branch;
    }

    /**
     * Never consults People and never fails because People is unavailable: this
     * service does not depend on another to change its own data.
     */
    @Transactional
    public Branch deactivate(UUID branchId) {
        Branch branch = require(branchId);
        branch.deactivate();
        publish("organization.branch.deactivated", branch, Map.of());
        return branch;
    }

    @Transactional
    public Branch reactivate(UUID branchId) {
        Branch branch = require(branchId);
        branch.reactivate();
        publish("organization.branch.updated", branch, Map.of("changedFields", List.of("status")));
        return branch;
    }

    @Transactional
    public Branch assignManager(UUID branchId, UUID staffId) {
        Branch branch = require(branchId);
        StaffSummary staff = peopleClient.confirmActiveStaff(TenantContext.require(), staffId)
                .filter(StaffSummary::active)
                .orElseThrow(() -> ApiException.ruleViolated(
                        "That person is not active staff of this gym."));
        branch.assignManager(staff.staffId());
        publish("organization.branch.updated", branch, Map.of("changedFields", List.of("manager")));
        return branch;
    }

    @Transactional(readOnly = true)
    public List<Branch> list(BranchStatus status, PageRequest page) {
        return branches.page(status, page.after().orElse(null), Limit.of(page.limit() + 1));
    }

    /** C23 (009): every branch of the tenant, open and closed, by name. */
    @Transactional(readOnly = true)
    public List<Branch> allByName() {
        return branches.findAll(org.springframework.data.domain.Sort.by("name", "id"));
    }

    @Transactional(readOnly = true)
    public Branch get(UUID branchId) {
        return require(branchId);
    }

    private Branch require(UUID branchId) {
        return branches.findById(branchId)
                .orElseThrow(() -> ApiException.notFound("The branch"));
    }

    private ApiException nameTaken() {
        return ApiException.conflict(ErrorTypes.BRANCH_NAME_TAKEN, "Branch name in use",
                "This gym already has a branch with that name.");
    }

    private void publish(String eventType, Branch branch, Map<String, Object> extra) {
        Map<String, Object> payload = new java.util.HashMap<>(extra);
        payload.put("branchId", branch.getId().toString());
        outbox.append(DomainEvent.performed(eventType, branch.getTenantId(), payload));
    }
}
