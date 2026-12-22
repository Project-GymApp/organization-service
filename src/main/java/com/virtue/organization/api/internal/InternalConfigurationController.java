package com.virtue.organization.api.internal;

import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationService;
import java.math.BigDecimal;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/internal/v1")
public class InternalConfigurationController {

    private final ConfigurationService configuration;

    public InternalConfigurationController(ConfigurationService configuration) {
        this.configuration = configuration;
    }

    public record OperatingConfiguration(String currency, String timezone,
            BigDecimal enrollmentFee) {

        static OperatingConfiguration of(Configuration configuration) {
            return new OperatingConfiguration(configuration.getCurrency(),
                    configuration.getTimezone(), configuration.getEnrollmentFee());
        }
    }

    @GetMapping("/configuration")
    public OperatingConfiguration get() {
        return OperatingConfiguration.of(configuration.current());
    }

    @GetMapping("/tenants/{tenantId}/configuration")
    public OperatingConfiguration ofGym(@PathVariable UUID tenantId) {
        return OperatingConfiguration.of(configuration.of(tenantId));
    }
}
