package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.domain.branch.BranchStatus;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

class BranchTest extends IntegrationTestBase {

    @Autowired
    private BranchService branches;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TransactionTemplate transactions;

    @AfterEach
    void clearScope() {
        TenantContext.clear();
    }

    private UUID aGym() {
        String slug = "branch-" + UUID.randomUUID().toString().substring(0, 8);
        return provisioning.provision(new Slug(slug), "Gym", null, null,
                "COP", "America/Bogota", BigDecimal.ZERO).getId();
    }

    private <T> T as(UUID tenantId, Supplier<T> work) {
        TenantContext.set(tenantId);
        try {
            return transactions.execute(status -> work.get());
        } finally {
            TenantContext.clear();
        }
    }

    @Test
    @DisplayName("a branch opens active and belongs to the gym that opened it")
    void opensActive() {
        UUID tenant = aGym();

        Branch branch = as(tenant, () -> branches.open("Sede Norte", "Cra 7", "Bogota",
                "norte@gym.com", "+57 1", 120));

        assertThat(branch.isActive()).isTrue();
        assertThat(branch.getTenantId()).isEqualTo(tenant);
        assertThat(branch.getCapacity()).isEqualTo(120);
    }

    @Test
    @DisplayName("branch names are unique within a gym, ignoring case")
    void namesAreUniqueWithinAGym() {
        UUID tenant = aGym();
        as(tenant, () -> branches.open("Sede Norte", null, null, null, null, null));

        assertThatThrownBy(() -> as(tenant,
                () -> branches.open("sede norte", null, null, null, null, null)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("already has a branch");
    }

    @Test
    @DisplayName("two gyms may each have a branch of the same name")
    void namesAreNotUniqueAcrossGyms() {
        UUID first = aGym();
        UUID second = aGym();

        Branch one = as(first, () -> branches.open("Sede Norte", null, null, null, null, null));
        Branch two = as(second, () -> branches.open("Sede Norte", null, null, null, null, null));

        assertThat(one.getId()).isNotEqualTo(two.getId());
        assertThat(one.getTenantId()).isNotEqualTo(two.getTenantId());
    }

    @Test
    @DisplayName("a deactivated branch stays readable, and reactivation restores it")
    void deactivationIsReversibleAndNonDestructive() {
        UUID tenant = aGym();
        Branch opened = as(tenant, () -> branches.open("Sede Sur", "Cra 9", "Cali", null, null, 80));

        as(tenant, () -> branches.deactivate(opened.getId()));

        Branch afterDeactivation = as(tenant, () -> branches.get(opened.getId()));
        assertThat(afterDeactivation.getStatus()).isEqualTo(BranchStatus.INACTIVE);
        assertThat(afterDeactivation.getAddress()).isEqualTo("Cra 9");
        assertThat(afterDeactivation.getCapacity()).isEqualTo(80);

        as(tenant, () -> branches.reactivate(opened.getId()));
        assertThat(as(tenant, () -> branches.get(opened.getId())).isActive()).isTrue();
    }

    @Test
    @DisplayName("deactivation succeeds with People unreachable and touches no assignment")
    void deactivationNeverDependsOnPeople() {
        UUID tenant = aGym();
        Branch branch = as(tenant, () -> branches.open("Sede Este", null, null, null, null, null));

        // People is not reachable here, so any call to it would fail.
        // Deactivation must not make one.
        Branch deactivated = as(tenant, () -> branches.deactivate(branch.getId()));

        assertThat(deactivated.getStatus()).isEqualTo(BranchStatus.INACTIVE);
        assertThat(deactivated.getManagerStaffId())
                .as("the recorded manager is left exactly as it was")
                .isEqualTo(branch.getManagerStaffId());
    }

    @Test
    @DisplayName("assigning a manager is refused while People cannot confirm the person")
    void managerAssignmentFailsClosed() {
        UUID tenant = aGym();
        Branch branch = as(tenant, () -> branches.open("Sede Oeste", null, null, null, null, null));

        assertThatThrownBy(() -> as(tenant,
                () -> branches.assignManager(branch.getId(), UUID.randomUUID())))
                .isInstanceOf(ApiException.class);

        assertThat(as(tenant, () -> branches.get(branch.getId())).getManagerStaffId())
                .as("no manager is recorded unvalidated")
                .isNull();
    }

    @Test
    @DisplayName("a branch of another gym is not found")
    void anotherGymsBranchIsNotFound() {
        UUID owner = aGym();
        UUID other = aGym();
        Branch branch = as(owner, () -> branches.open("Private", null, null, null, null, null));

        assertThatThrownBy(() -> as(other, () -> branches.get(branch.getId())))
                .as("indistinguishable from not existing")
                .isInstanceOf(ApiException.class);
    }

    @Test
    @DisplayName("listing returns only the acting gym's branches")
    void listingIsScopedToTheGym() {
        UUID first = aGym();
        UUID second = aGym();
        as(first, () -> branches.open("Only Mine", null, null, null, null, null));
        as(second, () -> branches.open("Only Theirs", null, null, null, null, null));

        var mine = as(first, () -> branches.list(null,
                com.virtue.organization.api.paging.PageRequest.of(50, null)));

        assertThat(mine).hasSize(1);
        assertThat(mine.getFirst().getName()).isEqualTo("Only Mine");
    }
}
