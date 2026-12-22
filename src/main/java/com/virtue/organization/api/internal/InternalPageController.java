package com.virtue.organization.api.internal;

import com.virtue.organization.domain.page.GymOnPage;
import com.virtue.organization.domain.page.GymPageService;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InternalPageController {

    private final GymPageService pages;

    public InternalPageController(GymPageService pages) {
        this.pages = pages;
    }

    public record ShownGym(UUID tenantId, String slug, String name, String timezone,
            List<UUID> activeBranchIds) {

        static ShownGym of(GymOnPage gym) {
            return new ShownGym(gym.tenant().getId(), gym.tenant().getSlug(), gym.tenant().getName(),
                    gym.configuration().getTimezone(),
                    gym.activeBranches().stream().map(b -> b.getId()).toList());
        }
    }

    @GetMapping("/internal/v1/tenants/by-slug/{slug}/page")
    public ShownGym page(@PathVariable String slug) {
        return ShownGym.of(pages.shown(slug));
    }
}
