package com.virtue.organization;

import com.virtue.organization.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * The whole application starts and wires together.
 *
 * <p>Worth keeping rather than deleting: it is the only test that would catch a
 * configuration property bound to a key that does not exist, a missing
 * auto-configuration, or a bean that cannot be constructed — each of which has
 * already happened once while building this service.
 *
 * <p>It needs a real database for the same reason every other integration test
 * does: Flyway creates the restricted role the application connects as.
 */
class OrganizationServiceApplicationTests extends IntegrationTestBase {

    @Test
    @DisplayName("the application context loads")
    void contextLoads() {
        // Failing to start is the assertion.
    }
}
