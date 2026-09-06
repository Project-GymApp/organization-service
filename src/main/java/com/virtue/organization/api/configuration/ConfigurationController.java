package com.virtue.organization.api.configuration;

import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/configuration")
public class ConfigurationController {

    private final ConfigurationService configuration;

    public ConfigurationController(ConfigurationService configuration) {
        this.configuration = configuration;
    }

    public record Update(String currency, String timezone, BigDecimal enrollmentFee,
            String branding, String preferences) {
    }

    public record ConfigurationResponse(String currency, String timezone, BigDecimal enrollmentFee,
            String branding, String preferences) {

        static ConfigurationResponse of(Configuration configuration) {
            return new ConfigurationResponse(configuration.getCurrency(),
                    configuration.getTimezone(), configuration.getEnrollmentFee(),
                    configuration.getBranding(), configuration.getPreferences());
        }
    }

    @GetMapping
    @PreAuthorize("hasAuthority('configuration.read')")
    public ConfigurationResponse get() {
        return ConfigurationResponse.of(configuration.current());
    }

    @PatchMapping
    @PreAuthorize("hasAuthority('configuration.update')")
    public ConfigurationResponse update(@Valid @RequestBody Update request) {
        return ConfigurationResponse.of(configuration.update(request.currency(),
                request.timezone(), request.enrollmentFee(), request.branding(),
                request.preferences()));
    }
}
