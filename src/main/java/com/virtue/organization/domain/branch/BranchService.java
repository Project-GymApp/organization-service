package com.virtue.organization.domain.branch;

import com.virtue.organization.domain.DomainException;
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
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class BranchService {

    private final BranchRepository branches;
    private final PeopleClient peopleClient;
    private final OutboxWriter outbox;
    private final TransactionTemplate transactions;

    public BranchService(BranchRepository branches, PeopleClient peopleClient, OutboxWriter outbox,
            TransactionTemplate transactions) {
        this.branches = branches;
        this.peopleClient = peopleClient;
        this.outbox = outbox;
        this.transactions = transactions;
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

    /** People is asked between two short transactions, so none is open while it answers. */
    public Branch assignManager(UUID branchId, UUID staffId) {
        transactions.executeWithoutResult(status -> require(branchId));
        StaffSummary staff = peopleClient.confirmActiveStaff(TenantContext.require(), staffId)
                .filter(StaffSummary::active)
                .orElseThrow(() -> DomainException.ruleViolated(
                        "That person is not active staff of this gym."));
        return transactions.execute(status -> {
            Branch branch = require(branchId);
            branch.assignManager(staff.staffId());
            publish("organization.branch.updated", branch,
                    Map.of("changedFields", List.of("manager")));
            return branch;
        });
    }

    /** One row past {@code limit}, so the caller can tell whether another page follows. */
    @Transactional(readOnly = true)
    public List<Branch> list(BranchStatus status, UUID after, int limit) {
        return branches.page(status, after, Limit.of(limit + 1));
    }

    /** Every branch of the tenant, open and closed, by name. */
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
                .orElseThrow(() -> DomainException.notFound("The branch"));
    }

    private DomainException nameTaken() {
        return new DomainException(DomainException.Reason.BRANCH_NAME_TAKEN, "Branch name in use",
                "This gym already has a branch with that name.");
    }

    private void publish(String eventType, Branch branch, Map<String, Object> extra) {
        Map<String, Object> payload = new java.util.HashMap<>(extra);
        payload.put("branchId", branch.getId().toString());
        outbox.append(DomainEvent.performed(eventType, branch.getTenantId(), payload));
    }
}
