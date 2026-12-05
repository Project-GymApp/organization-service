package com.virtue.organization.support;

import com.virtue.organization.client.ServiceCredentials;
import com.virtue.organization.client.people.PeopleClient;
import com.virtue.organization.client.people.StaffSummary;
import com.virtue.organization.client.subscription.SubscriptionClient;
import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * Stand-ins for People and Platform Subscription, in the one shared
 * context. A gym or person nobody told them about falls through to the real
 * client, which fails closed - exactly what the existing tests rely on.
 */
@TestConfiguration
public class Stubs {

    /** tenantId -> Platform Subscription's subscriptionStatus. */
    public static final Map<UUID, String> SUBSCRIPTIONS = new ConcurrentHashMap<>();
    /** staffId -> the person's user id (active staff). */
    public static final Map<UUID, UUID> STAFF = new ConcurrentHashMap<>();
    /** Calls to Platform Subscription, to prove none is made when none is needed. */
    public static final java.util.concurrent.atomic.AtomicInteger C10_CALLS = new java.util.concurrent.atomic.AtomicInteger();

    @Bean
    @Primary
    SubscriptionClient subscriptionStub(ServiceCredentials credentials) {
        return new SubscriptionClient("http://localhost:1", Duration.ofSeconds(1), credentials) {
            @Override
            public boolean isActive(UUID tenantId) {
                C10_CALLS.incrementAndGet();
                String status = SUBSCRIPTIONS.get(tenantId);
                return status == null ? super.isActive(tenantId) : "ACTIVE".equals(status);
            }
        };
    }

    @Bean
    @Primary
    PeopleClient peopleStub(ServiceCredentials credentials) {
        return new PeopleClient("http://localhost:1", Duration.ofSeconds(1), credentials) {
            @Override
            public Optional<StaffSummary> confirmActiveStaff(UUID tenantId, UUID staffId) {
                UUID user = STAFF.get(staffId);
                return user == null ? super.confirmActiveStaff(tenantId, staffId)
                        : Optional.of(new StaffSummary(staffId, user, true));
            }
        };
    }
}
