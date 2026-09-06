package com.virtue.organization.domain.configuration;

import com.virtue.organization.api.error.ApiException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Currency;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A gym's operating configuration. Exactly one per tenant (spec FR-030), which
 * the unique constraint on {@code tenant_id} makes a database fact.
 *
 * <p>The enrollment fee is served to Membership &amp; Billing as a value to copy,
 * never as a reference to re-read: changing it must not alter enrollments already
 * recorded (spec FR-033).
 */
@Entity
@Table(name = "configurations")
public class Configuration {

    @Id
    private UUID id;

    @Column(name = "tenant_id", nullable = false, unique = true)
    private UUID tenantId;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private String timezone;

    @Column(name = "enrollment_fee", nullable = false)
    private BigDecimal enrollmentFee;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String branding;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private String preferences;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Configuration() {
    }

    public static Configuration create(UUID tenantId, String currency, String timezone,
            BigDecimal enrollmentFee) {
        Configuration configuration = new Configuration();
        configuration.id = UUID.randomUUID();
        configuration.tenantId = tenantId;
        configuration.currency = validCurrency(currency);
        configuration.timezone = validTimezone(timezone);
        configuration.enrollmentFee = validFee(enrollmentFee);
        configuration.branding = "{}";
        configuration.preferences = "{}";
        configuration.createdAt = Instant.now();
        configuration.updatedAt = configuration.createdAt;
        return configuration;
    }

    public void update(String currency, String timezone, BigDecimal enrollmentFee,
            String branding, String preferences) {
        if (currency != null) {
            this.currency = validCurrency(currency);
        }
        if (timezone != null) {
            this.timezone = validTimezone(timezone);
        }
        if (enrollmentFee != null) {
            this.enrollmentFee = validFee(enrollmentFee);
        }
        if (branding != null) {
            this.branding = branding;
        }
        if (preferences != null) {
            this.preferences = preferences;
        }
        this.updatedAt = Instant.now();
    }

    /**
     * Money and dates cross service boundaries, so an unrecognised code would
     * become an ambiguity in another service's records rather than a local
     * mistake (spec FR-035).
     */
    private static String validCurrency(String code) {
        try {
            return Currency.getInstance(code).getCurrencyCode();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw ApiException.ruleViolated("'" + code + "' is not a recognised currency code.");
        }
    }

    private static String validTimezone(String zone) {
        try {
            return ZoneId.of(zone).getId();
        } catch (Exception e) {
            throw ApiException.ruleViolated("'" + zone + "' is not a recognised timezone.");
        }
    }

    private static BigDecimal validFee(BigDecimal fee) {
        if (fee == null || fee.signum() < 0) {
            throw ApiException.ruleViolated("The enrollment fee cannot be negative.");
        }
        return fee;
    }

    public UUID getId() {
        return id;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public String getCurrency() {
        return currency;
    }

    public String getTimezone() {
        return timezone;
    }

    public BigDecimal getEnrollmentFee() {
        return enrollmentFee;
    }

    public String getBranding() {
        return branding;
    }

    public String getPreferences() {
        return preferences;
    }
}
