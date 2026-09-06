package com.virtue.organization.domain.configuration;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.events.DomainEvent;
import com.virtue.organization.events.OutboxWriter;
import com.virtue.organization.security.TenantContext;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ConfigurationService {

    private final ConfigurationRepository configurations;
    private final OutboxWriter outbox;

    public ConfigurationService(ConfigurationRepository configurations, OutboxWriter outbox) {
        this.configurations = configurations;
        this.outbox = outbox;
    }

    @Transactional(readOnly = true)
    public Configuration current() {
        return require();
    }

    @Transactional
    public Configuration update(String currency, String timezone, BigDecimal enrollmentFee,
            String branding, String preferences) {
        Configuration configuration = require();
        List<String> changed = changedFields(configuration, currency, timezone, enrollmentFee,
                branding, preferences);
        configuration.update(currency, timezone, enrollmentFee, branding, preferences);
        if (!changed.isEmpty()) {
            outbox.append(DomainEvent.staffAction("organization.configuration.changed",
                    TenantContext.require(), null, Map.of("changedFields", changed)));
        }
        return configuration;
    }

    private List<String> changedFields(Configuration current, String currency, String timezone,
            BigDecimal enrollmentFee, String branding, String preferences) {
        List<String> changed = new ArrayList<>();
        if (currency != null && !currency.equalsIgnoreCase(current.getCurrency())) {
            changed.add("currency");
        }
        if (timezone != null && !timezone.equals(current.getTimezone())) {
            changed.add("timezone");
        }
        if (enrollmentFee != null && enrollmentFee.compareTo(current.getEnrollmentFee()) != 0) {
            changed.add("enrollmentFee");
        }
        if (branding != null && !branding.equals(current.getBranding())) {
            changed.add("branding");
        }
        if (preferences != null && !preferences.equals(current.getPreferences())) {
            changed.add("preferences");
        }
        return changed;
    }

    private Configuration require() {
        return configurations.findByTenantId(TenantContext.require())
                .orElseThrow(() -> ApiException.notFound("The configuration"));
    }
}
