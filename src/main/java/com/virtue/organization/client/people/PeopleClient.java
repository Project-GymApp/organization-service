package com.virtue.organization.client.people;

import com.virtue.organization.api.error.ApiException;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Confirms with People that a person exists, is active and is staff of this
 * tenant (001 contract C4).
 *
 * <p>This is the service's only outbound dependency, and it is used at exactly
 * two moments: nominating a tenant owner, and assigning a branch manager.
 *
 * <h2>Fails closed</h2>
 * If People cannot be reached the assignment is refused rather than recorded
 * unvalidated (spec FR-072). Recording an unvalidated owner would put a person
 * who may not exist in charge of a gym.
 *
 * <h2>Never called for deactivation</h2>
 * Deactivating a branch makes no call here at all (clarification C3). This
 * service never depends on People to change its own data, which is what keeps
 * the dependency acyclic and lets a branch be closed while People is down.
 *
 * <h2>People does not exist yet</h2>
 * It is feature 003. Until then every call fails, and every operation that needs
 * one is refused with 503 — which is the specified behaviour, not a workaround.
 */
@Component
public class PeopleClient {

    private static final Logger log = LoggerFactory.getLogger(PeopleClient.class);

    private final RestClient restClient;

    public PeopleClient(
            @Value("${virtue.clients.people.base-url:http://people-service:8082}") String baseUrl,
            @Value("${virtue.clients.people.timeout:2s}") Duration timeout) {
        // Built directly rather than from an injected builder: this is the only
        // outbound call the service makes, and the timeout matters more than the
        // shared configuration would. 001 fixes 2s for validation reads, and a
        // call that hangs would hold up a gym owner assigning a manager.
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * @return the staff member, or empty when People says they do not exist
     * @throws ApiException 503 when People cannot be reached — never a silent
     *     "not found", which would be indistinguishable from a real answer
     */
    public Optional<StaffSummary> confirmActiveStaff(UUID staffId) {
        try {
            StaffSummary summary = restClient.get()
                    .uri("/internal/v1/staff/{staffId}/active", staffId)
                    .retrieve()
                    .body(StaffSummary.class);
            return Optional.ofNullable(summary);
        } catch (RestClientException e) {
            log.warn("Could not confirm staff {} with People", staffId, e);
            throw ApiException.dependencyUnavailable(
                    "The person could not be verified right now. Try again shortly.");
        }
    }
}
