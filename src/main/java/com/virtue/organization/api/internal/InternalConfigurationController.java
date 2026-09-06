package com.virtue.organization.api.internal;

import com.virtue.organization.domain.configuration.Configuration;
import com.virtue.organization.domain.configuration.ConfigurationService;
import java.math.BigDecimal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Contract C6. Branding and preferences are omitted: they are not other
 * services' business, and a published contract is narrower than the model.
 *
 * <p>Membership and Billing copies the enrollment fee into each enrollment, so a
 * later change here cannot alter what was already recorded.
 */
@RestController
@RequestMapping("/internal/v1/configuration")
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

    @GetMapping
    public OperatingConfiguration get() {
        return OperatingConfiguration.of(configuration.current());
    }
}
