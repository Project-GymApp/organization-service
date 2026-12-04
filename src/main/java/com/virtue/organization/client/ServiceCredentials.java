package com.virtue.organization.client;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.RSAPublicKeySpec;
import java.time.Duration;
import java.util.Base64;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.http.converter.FormHttpMessageConverter;
import org.springframework.security.oauth2.client.http.OAuth2ErrorResponseErrorHandler;
import org.springframework.security.oauth2.core.http.converter.OAuth2AccessTokenResponseHttpMessageConverter;
import org.springframework.security.oauth2.client.AuthorizedClientServiceOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.ClientCredentialsOAuth2AuthorizedClientProvider;
import org.springframework.security.oauth2.client.InMemoryOAuth2AuthorizedClientService;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.endpoint.NimbusJwtClientAuthenticationParametersConverter;
import org.springframework.security.oauth2.client.endpoint.OAuth2ClientCredentialsGrantRequest;
import org.springframework.security.oauth2.client.endpoint.RestClientClientCredentialsTokenResponseClient;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

/**
 * Service tokens this service presents to others (001 contract C21), obtained
 * from Auth with OAuth 2.0 client credentials and a {@code private_key_jwt}
 * assertion signed by this service's own key.
 *
 * <p>Spring Security does the work: it signs the assertion ({@code iss} and
 * {@code sub} this client id, {@code aud} the token URI, a fresh {@code jti},
 * 60 seconds), caches the token and renews it a minute before it expires. Only
 * C21's {@code audience} parameter is added here.
 *
 * <p>With no key configured the service still starts (spec FR-073), and every
 * call needing a token is refused as if its target were unreachable.
 */
@Component
public class ServiceCredentials {

    private static final Logger log = LoggerFactory.getLogger(ServiceCredentials.class);

    /** C21's table, this service's row: audience and the scopes it is granted there. */
    private static final String PEOPLE = "people";
    private static final String PEOPLE_SCOPE = "people:staff-active";
    /** C10 (010): what a gym's subscription says, asked before a gym is completed. */
    private static final String SUBSCRIPTION = "platform-subscription";
    private static final String SUBSCRIPTION_SCOPE = "subscription:entitlements";

    private final String clientId;
    private final OAuth2AuthorizedClientManager manager;

    public ServiceCredentials(
            @Value("${virtue.service-credentials.client-id:organization}") String clientId,
            @Value("${virtue.service-credentials.key-id:}") String keyId,
            @Value("${virtue.service-credentials.private-key:}") String privateKey,
            @Value("${virtue.service-credentials.token-uri}") String tokenUri,
            @Value("${virtue.service-credentials.timeout:2s}") Duration timeout) throws Exception {
        this.clientId = clientId;
        if (privateKey.isBlank() || keyId.isBlank()) {
            log.warn("No service key configured (virtue.service-credentials.private-key, key-id): "
                    + "calls to other services' internal contracts will be refused");
            this.manager = null;
            return;
        }
        JWK key = rsaKey(keyId, privateKey);

        ClientRegistration people = ClientRegistration.withRegistrationId(PEOPLE)
                .clientId(clientId)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .clientAuthenticationMethod(ClientAuthenticationMethod.PRIVATE_KEY_JWT)
                .scope(PEOPLE_SCOPE)
                .tokenUri(tokenUri)
                .build();

        ClientRegistration subscription = ClientRegistration.withRegistrationId(SUBSCRIPTION)
                .clientId(clientId)
                .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
                .clientAuthenticationMethod(ClientAuthenticationMethod.PRIVATE_KEY_JWT)
                .scope(SUBSCRIPTION_SCOPE)
                .tokenUri(tokenUri)
                .build();

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(timeout);
        requestFactory.setReadTimeout(timeout);
        RestClientClientCredentialsTokenResponseClient tokens =
                new RestClientClientCredentialsTokenResponseClient();
        // Spring's default client plus a timeout: the same converters and error
        // handler, so an OAuth error from Auth still reads as one.
        tokens.setRestClient(RestClient.builder()
                .requestFactory(requestFactory)
                .messageConverters(converters -> {
                    converters.clear();
                    converters.add(new FormHttpMessageConverter());
                    converters.add(new OAuth2AccessTokenResponseHttpMessageConverter());
                })
                .defaultStatusHandler(new OAuth2ErrorResponseErrorHandler())
                .build());
        tokens.addParametersConverter(
                new NimbusJwtClientAuthenticationParametersConverter<>(registration -> key));
        tokens.addParametersConverter(ServiceCredentials::audience);

        ClientCredentialsOAuth2AuthorizedClientProvider provider =
                new ClientCredentialsOAuth2AuthorizedClientProvider();
        provider.setAccessTokenResponseClient(tokens);

        InMemoryClientRegistrationRepository registrations =
                new InMemoryClientRegistrationRepository(people, subscription);
        AuthorizedClientServiceOAuth2AuthorizedClientManager manager =
                new AuthorizedClientServiceOAuth2AuthorizedClientManager(registrations,
                        new InMemoryOAuth2AuthorizedClientService(registrations));
        manager.setAuthorizedClientProvider(provider);
        this.manager = manager;
    }

    /**
     * A bearer token for People's contracts.
     *
     * @throws IllegalStateException when none can be obtained: no key, Auth
     *     unreachable, or Auth refused this service
     */
    public String forPeople() {
        return token(PEOPLE);
    }

    /** A bearer token for Platform Subscription's C10. Same failure rules as {@link #forPeople()}. */
    public String forSubscription() {
        return token(SUBSCRIPTION);
    }

    private String token(String registrationId) {
        if (manager == null) {
            throw new IllegalStateException("No service key configured");
        }
        // One fixed principal: the token is this service's, not the staff
        // member's whose request happens to need it.
        OAuth2AuthorizedClient client = manager.authorize(OAuth2AuthorizeRequest
                .withClientRegistrationId(registrationId).principal(clientId).build());
        if (client == null) {
            throw new IllegalStateException("Auth issued no token");
        }
        return client.getAccessToken().getTokenValue();
    }

    private static LinkedMultiValueMap<String, String> audience(
            OAuth2ClientCredentialsGrantRequest request) {
        LinkedMultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("audience", request.getClientRegistration().getRegistrationId());
        return parameters;
    }

    /** Base64 PKCS#8, as {@code virtue.security.jwt.public-key} is base64 X.509. */
    private static JWK rsaKey(String keyId, String privateKey) throws Exception {
        byte[] der = Base64.getDecoder().decode(privateKey
                .replace("-----BEGIN PRIVATE KEY-----", "")
                .replace("-----END PRIVATE KEY-----", "")
                .replaceAll("\\s", ""));
        KeyFactory rsa = KeyFactory.getInstance("RSA");
        RSAPrivateCrtKey priv = (RSAPrivateCrtKey) rsa.generatePrivate(new PKCS8EncodedKeySpec(der));
        RSAPublicKey pub = (RSAPublicKey) rsa.generatePublic(
                new RSAPublicKeySpec(priv.getModulus(), priv.getPublicExponent()));
        return new RSAKey.Builder(pub).privateKey(priv).keyID(keyId)
                .keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256).build();
    }
}
