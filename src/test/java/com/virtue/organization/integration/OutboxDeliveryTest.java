package com.virtue.organization.integration;

import static org.assertj.core.api.Assertions.assertThat;
import com.virtue.organization.domain.branch.BranchService;
import com.virtue.organization.domain.tenant.Slug;
import com.virtue.organization.domain.tenant.TenantProvisioningService;
import com.virtue.organization.events.OutboxRecord;
import com.virtue.organization.events.OutboxRelay;
import com.virtue.organization.events.OutboxRepository;
import com.virtue.organization.security.TenantContext;
import com.virtue.organization.support.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * The guarantee the outbox exists to provide: an event cannot be lost once the
 * change that produced it has committed, and publishing can never fail the
 * business operation that produced it.
 */
class OutboxDeliveryTest extends IntegrationTestBase {

    /**
     * A broker that can be switched between working and unreachable.
     *
     * <p>The relay under test is built around it rather than the application's
     * own: replacing a bean would create a second Spring context, and both would
     * try to bind the operator port.
     */
    private static final class SwitchableBroker extends RabbitTemplate {
        private boolean reachable = true;
        private int published;

        @Override
        public void convertAndSend(String exchange, String routingKey, Object message) {
            if (!reachable) {
                throw new AmqpConnectException(new RuntimeException("broker unreachable"));
            }
            published++;
        }
    }

    private final SwitchableBroker broker = new SwitchableBroker();
    private OutboxRelay relay;

    @Autowired
    private OutboxRepository outbox;

    @Autowired
    private BranchService branches;

    @Autowired
    private TenantProvisioningService provisioning;

    @Autowired
    private TransactionTemplate transactions;

    @org.junit.jupiter.api.BeforeEach
    void buildRelay() {
        relay = new OutboxRelay(outbox, broker, 500, 10);
    }

    /**
     * The relay is built directly rather than injected, so it carries no
     * transactional proxy: its updates need a transaction of their own to flush.
     */
    private void drain() {
        transactions.executeWithoutResult(status -> relay.drain());
    }

    @AfterEach
    void clearScope() {
        TenantContext.clear();
    }

    private UUID aGym() {
        String slug = "outbox-" + UUID.randomUUID().toString().substring(0, 8);
        return provisioning.provision(new Slug(slug), "Gym", null, null,
                "COP", "America/Bogota", BigDecimal.ZERO).getId();
    }

    private <T> T as(UUID tenantId, Supplier<T> work) {
        TenantContext.set(tenantId);
        try {
            return transactions.execute(status -> work.get());
        } finally {
            TenantContext.clear();
        }
    }

    private List<OutboxRecord> unpublished() {
        return outbox.findByPublishedAtIsNullAndAttemptsLessThanOrderByOccurredAtAsc(
                Integer.MAX_VALUE, org.springframework.data.domain.Limit.of(500));
    }

    @Test
    @DisplayName("a business change succeeds while the broker is unavailable")
    void brokerOutageDoesNotFailTheOperation() {
        broker.reachable = false;
        UUID tenant = aGym();

        var branch = as(tenant, () -> branches.open("Sede Norte", null, null, null, null, null));
        drain();

        assertThat(branch.getId()).isNotNull();
        assertThat(unpublished())
                .as("the event waits rather than being lost")
                .anySatisfy(record -> assertThat(record.getEventType())
                        .isEqualTo("organization.branch.created"));
    }

    @Test
    @DisplayName("events accumulate during the outage and drain once on recovery")
    void eventsDrainOnRecovery() {
        broker.reachable = false;
        UUID tenant = aGym();
        as(tenant, () -> branches.open("Sede Sur", null, null, null, null, null));
        drain();

        int waiting = unpublished().size();
        assertThat(waiting).isPositive();

        broker.reachable = true;
        drain();

        assertThat(unpublished())
                .as("everything that was waiting is published")
                .isEmpty();

        drain();
        assertThat(unpublished())
                .as("a second drain republishes nothing")
                .isEmpty();
    }

    @Test
    @DisplayName("a failed publish is counted, so an undeliverable event is visible")
    void failuresAreCounted() {
        broker.reachable = false;
        UUID tenant = aGym();
        as(tenant, () -> branches.open("Sede Este", null, null, null, null, null));

        drain();
        drain();

        assertThat(unpublished())
                .filteredOn(record -> "organization.branch.created".equals(record.getEventType()))
                .allSatisfy(record -> assertThat(record.getAttempts()).isGreaterThanOrEqualTo(2));
    }

    @Test
    @DisplayName("a full batch of events that used up their attempts does not stop newer ones")
    void exhaustedEventsDoNotBlockNewerOnes() {
        broker.reachable = false;
        UUID tenant = aGym();
        as(tenant, () -> branches.open("Sede Oeste", null, null, null, null, null));
        // One attempt allowed: everything waiting now has used it up.
        OutboxRelay oneAttempt = new OutboxRelay(outbox, broker, 500, 1);
        transactions.executeWithoutResult(status -> oneAttempt.drain());
        int exhausted = unpublished().size();
        assertThat(exhausted).isPositive();

        broker.reachable = true;
        as(tenant, () -> branches.open("Sede Nueva", null, null, null, null, null));
        // A batch exactly the size of the exhausted backlog: the old query filled it with them.
        OutboxRelay sameBatch = new OutboxRelay(outbox, broker, exhausted, 1);
        transactions.executeWithoutResult(status -> sameBatch.drain());

        assertThat(unpublished())
                .as("the newer event went out past the exhausted ones")
                .noneSatisfy(record -> assertThat(record.getPayload()).contains("Sede Nueva"));
        drain(); // the exhausted rows still have attempts left under the default relay
        assertThat(unpublished()).isEmpty();
    }

    @Test
    @DisplayName("a rolled back change leaves no event behind")
    void rollbackLeavesNoEvent() {
        UUID tenant = aGym();
        int before = unpublished().size();

        try {
            as(tenant, () -> {
                branches.open("Doomed", null, null, null, null, null);
                throw new IllegalStateException("deliberate rollback");
            });
        } catch (IllegalStateException expected) {
            // The transaction is what rolls back; the event goes with it.
        }

        assertThat(unpublished())
                .as("the event and the change commit together or not at all")
                .hasSize(before);
    }
}
