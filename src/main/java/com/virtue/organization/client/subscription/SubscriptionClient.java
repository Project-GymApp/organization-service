package com.virtue.organization.client.subscription;

import com.virtue.organization.api.error.ApiException;
import com.virtue.organization.client.ServiceCredentials;
import java.time.Duration;
import java.util.Map;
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
 * Asks Platform Subscription (C10) whether a gym has an active subscription,
 * before any gym is completed. Never called inside a transaction.
 */
@Component
public class SubscriptionClient {

    private static final Logger log = LoggerFactory.getLogger(SubscriptionClient.class);

    private final RestClient restClient;
    private final ServiceCredentials credentials;

    public SubscriptionClient(
            @Value("${virtue.clients.subscription.base-url}") String baseUrl,
            @Value("${virtue.clients.subscription.timeout:2s}") Duration timeout,
            ServiceCredentials credentials) {
        this.credentials = credentials;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
    }

    /**
     * @return true only for {@code ACTIVE}; {@code NONE} and {@code CANCELLED} are false
     * @throws ApiException 503 when no answer can be had: a gym is never completed on a guess
     */
    public boolean isActive(UUID tenantId) {
        try {
            @SuppressWarnings("unchecked")
            Map<String, Object> body = restClient.get()
                    .uri("/internal/v1/tenants/{tenantId}/entitlements", tenantId)
                    .headers(headers -> headers.setBearerAuth(credentials.forSubscription()))
                    .retrieve()
                    .body(Map.class);
            return body != null && "ACTIVE".equals(body.get("subscriptionStatus"));
        } catch (RestClientException | OAuth2AuthorizationException | IllegalStateException e) {
            log.warn("Could not read the subscription of {}", tenantId, e);
            throw ApiException.dependencyUnavailable(
                    "The subscription could not be verified right now. Try again shortly.");
        }
    }
}
