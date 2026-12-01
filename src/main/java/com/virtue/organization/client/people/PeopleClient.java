package com.virtue.organization.client.people;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.client.ServiceCredentials;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * Confirms a person is active staff of this tenant, before they are recorded as
 * a tenant owner or a branch manager.
 *
 * <p>People is feature 003, so until it exists every call here fails and every
 * operation needing one is refused. That is the specified behaviour.
 */
@Component
public class PeopleClient {

    private static final Logger log = LoggerFactory.getLogger(PeopleClient.class);

    private static final String TENANT_HEADER = "X-Virtue-Tenant-Id";

    private final RestClient restClient;
    private final ServiceCredentials credentials;

    public PeopleClient(
            @Value("${virtue.clients.people.base-url:http://people-service:8082}") String baseUrl,
            @Value("${virtue.clients.people.timeout:2s}") Duration timeout,
            ServiceCredentials credentials) {
        this.credentials = credentials;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    /**
     * @throws ApiException when People is unreachable, so the caller refuses
     *     rather than recording an owner who may not exist
     */
    public Optional<StaffSummary> confirmActiveStaff(UUID tenantId, UUID staffId) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/v1/staff/{staffId}/active", staffId)
                    // People is tenant-scoped and this call carries no session:
                    // provisioning happens before any staff session for the
                    // tenant can exist. Without the tenant, People could only
                    // answer by identifier alone — a cross-tenant read
                    // (001 contracts C4, amended 2026-09-18).
                    .header(TENANT_HEADER, tenantId.toString())
                    // People trusts that tenant because Auth vouches for this
                    // caller and this contract (001 C21).
                    .headers(headers -> headers.setBearerAuth(credentials.forPeople()))
                    .retrieve()
                    .body(StaffSummary.class));
        } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
            log.warn("Could not confirm staff {} with People", staffId, e);
            throw ApiException.dependencyUnavailable(
                    "The person could not be verified right now. Try again shortly.");
        }
    }
}
