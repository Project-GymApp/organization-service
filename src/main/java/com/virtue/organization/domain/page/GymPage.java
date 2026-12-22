package com.virtue.organization.domain.page;

import com.virtue.organization.domain.DomainException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "gym_pages")
public class GymPage {

    static final int MAX_DESCRIPTION = 500;

    @Id
    @Column(name = "tenant_id")
    private UUID tenantId;

    @Column(nullable = false)
    private boolean published;

    private String description;

    private String whatsapp;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected GymPage() {
    }

    public static GymPage untouched(UUID tenantId) {
        GymPage page = new GymPage();
        page.tenantId = tenantId;
        page.createdAt = Instant.now();
        page.updatedAt = page.createdAt;
        return page;
    }

    public void change(boolean published, String description, String whatsapp) {
        String text = validDescription(description);
        String number = validWhatsapp(whatsapp);
        this.published = published;
        this.description = text;
        this.whatsapp = number;
        this.updatedAt = Instant.now();
    }

    private static String validDescription(String description) {
        String text = description == null ? "" : description.strip();
        if (text.length() > MAX_DESCRIPTION) {
            throw DomainException.invalid("description", "must have at most " + MAX_DESCRIPTION + " characters");
        }
        return text.isEmpty() ? null : text;
    }

    private static String validWhatsapp(String whatsapp) {
        String number = whatsapp == null ? "" : whatsapp.replaceAll("[\\s().-]", "");
        if (number.isEmpty()) {
            return null;
        }
        if (!number.matches("\\+[1-9][0-9]{7,14}") || number.startsWith("+57") && number.length() != 13) {
            throw DomainException.invalid("whatsapp",
                    "must start with + and the country code; a number of Colombia has 10 digits after +57");
        }
        return number;
    }

    public UUID getTenantId() {
        return tenantId;
    }

    public boolean isPublished() {
        return published;
    }

    public String getDescription() {
        return description;
    }

    public String getWhatsapp() {
        return whatsapp;
    }
}
