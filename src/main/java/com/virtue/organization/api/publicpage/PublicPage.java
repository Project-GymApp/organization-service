package com.virtue.organization.api.publicpage;

import com.virtue.organization.domain.branch.Branch;
import com.virtue.organization.domain.page.GymOnPage;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record PublicPage(String slug, String name, String logo, String description, String whatsapp,
        String phone, String currency, BigDecimal enrollmentFee, List<PublicBranch> branches) {

    public record PublicBranch(UUID branchId, String name, String address, String city, String phone) {

        static PublicBranch of(Branch branch) {
            return new PublicBranch(branch.getId(), branch.getName(), branch.getAddress(),
                    branch.getCity(), branch.getPhone());
        }
    }

    public static PublicPage of(GymOnPage gym) {
        return new PublicPage(gym.tenant().getSlug(), gym.tenant().getName(), null,
                gym.page().getDescription(), gym.page().getWhatsapp(), gym.tenant().getPhone(),
                gym.configuration().getCurrency(), gym.configuration().getEnrollmentFee(),
                gym.activeBranches().stream().map(PublicBranch::of).toList());
    }
}
