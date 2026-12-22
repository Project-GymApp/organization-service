package com.virtue.organization.api.page;

import com.virtue.organization.api.publicpage.PublicPage;
import com.virtue.organization.domain.page.GymOnPage;
import com.virtue.organization.domain.page.GymPageService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tenant/page")
public class GymPageController {

    private final GymPageService pages;

    public GymPageController(GymPageService pages) {
        this.pages = pages;
    }

    public record Settings(@NotNull Boolean published, String description, String whatsapp) {
    }

    public record SettingsResponse(boolean published, String description, String whatsapp,
            String address, PublicPage preview) {

        static SettingsResponse of(GymOnPage gym) {
            return new SettingsResponse(gym.page().isPublished(), gym.page().getDescription(),
                    gym.page().getWhatsapp(), "/gimnasio/" + gym.tenant().getSlug(), PublicPage.of(gym));
        }
    }

    @GetMapping
    @PreAuthorize("hasAuthority('tenant.read')")
    public SettingsResponse get() {
        return SettingsResponse.of(pages.current());
    }

    @PutMapping
    @PreAuthorize("hasAuthority('tenant.update')")
    public SettingsResponse put(@Valid @RequestBody Settings settings) {
        return SettingsResponse.of(pages.change(settings.published(), settings.description(), settings.whatsapp()));
    }
}
