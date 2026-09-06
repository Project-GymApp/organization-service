package com.virtue.organization.client.people;

import java.util.UUID;

/**
 * What People tells us about a staff member (001 contract C4).
 *
 * <p>Deliberately minimal: this service needs to know a person exists and is
 * active, not who they are. Personal data stays in the service that owns it.
 */
public record StaffSummary(UUID staffId, UUID userId, boolean active) {
}
