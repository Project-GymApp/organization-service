package com.virtue.organization.api.publicpage;

import com.virtue.organization.domain.page.GymOnPage;
import com.virtue.organization.domain.page.GymPageService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.HtmlUtils;

@RestController
@RequestMapping("/public/v1/gyms/{slug}/page")
public class PublicPageController {

    private static final String HEAD = """
            <title>%1$s</title>
            <meta name="description" content="%2$s">
            <meta name="robots" content="index">
            <meta property="og:type" content="website">
            <meta property="og:title" content="%1$s">
            <meta property="og:description" content="%2$s">
            <meta property="og:image" content="%3$s/site/compartir.jpg">
            <meta property="og:url" content="%3$s/gimnasio/%4$s">
            """;

    private final GymPageService pages;
    private final String baseUrl;

    public PublicPageController(GymPageService pages, @Value("${virtue.public.base-url}") String baseUrl) {
        this.pages = pages;
        this.baseUrl = escaped(baseUrl.replaceAll("/+$", ""));
    }

    @GetMapping
    public PublicPage page(@PathVariable String slug) {
        return PublicPage.of(pages.shown(slug));
    }

    @GetMapping(path = "/head", produces = "text/html;charset=UTF-8")
    public String head(@PathVariable String slug) {
        GymOnPage gym = pages.shown(slug);
        String name = gym.tenant().getName();
        String description = gym.page().getDescription() == null
                ? "Planes, horario y sedes de " + name + ". Regístrate en línea."
                : gym.page().getDescription();
        return HEAD.formatted(escaped(name), escaped(description), baseUrl, escaped(gym.tenant().getSlug()));
    }

    private static String escaped(String text) {
        return HtmlUtils.htmlEscape(text.replaceAll("\\s+", " "), "UTF-8");
    }
}
