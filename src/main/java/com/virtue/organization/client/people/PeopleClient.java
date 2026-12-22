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

    public Optional<StaffSummary> confirmActiveStaff(UUID tenantId, UUID staffId) {
        try {
            return Optional.ofNullable(restClient.get()
                    .uri("/internal/v1/staff/{staffId}/active", staffId)
                    .header(TENANT_HEADER, tenantId.toString())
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
