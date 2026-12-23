package com.virtue.organization.api.page;

import com.virtue.organization.api.publicpage.PublicPage;
import com.virtue.organization.domain.page.GymPageService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/page-gym")
public class PageGymController {

    private final GymPageService pages;

    public PageGymController(GymPageService pages) {
        this.pages = pages;
    }

    @GetMapping
    public PublicPage get() {
        return PublicPage.of(pages.current());
    }
}
