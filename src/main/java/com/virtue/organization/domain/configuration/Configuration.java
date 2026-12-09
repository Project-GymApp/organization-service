package com.virtue.organization.domain.configuration;

import com.virtue.organization.domain.DomainException;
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
 * Exactly one per tenant, enforced by a unique constraint rather than convention.
 *
 * <p>The enrollment fee is served to Membership &amp; Billing as a value to copy,
 * never a reference to re-read, so changing it cannot alter recorded enrollments.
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

    /** Validated because it crosses service boundaries and gets copied into their records. */
    private static String validCurrency(String code) {
        try {
            return Currency.getInstance(code).getCurrencyCode();
        } catch (IllegalArgumentException | NullPointerException e) {
            throw DomainException.ruleViolated("'" + code + "' is not a recognised currency code.");
        }
    }

    private static String validTimezone(String zone) {
        try {
            return ZoneId.of(zone).getId();
        } catch (Exception e) {
            throw DomainException.ruleViolated("'" + zone + "' is not a recognised timezone.");
        }
    }

    private static BigDecimal validFee(BigDecimal fee) {
        if (fee == null || fee.signum() < 0) {
            throw DomainException.ruleViolated("The enrollment fee cannot be negative.");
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
