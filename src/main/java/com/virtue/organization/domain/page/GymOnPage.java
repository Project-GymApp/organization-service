package com.virtue.organization.domain.page;

import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.tenant.Tenant;
import java.util.List;

public record GymOnPage(Tenant tenant, GymPage page, Configuration configuration, List<Branch> activeBranches) {
}
