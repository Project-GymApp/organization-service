package com.virtue.organization.client.people;

import java.util.UUID;

public record StaffSummary(UUID staffId, UUID userId, boolean active) {
}
