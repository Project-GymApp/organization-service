package com.virtue.organization.security;

import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import org.apache.catalina.connector.Connector;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.tomcat.servlet.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;

/**
 * Two surfaces on two ports: staff tokens on the application port; an operator's
 * token from the console, or the server's credential, on the operator one.
 *
 * <p>Separate ports rather than a path prefix, so one misconfigured route cannot
 * put tenant provisioning on the internet.
 */
@Configuration
@EnableConfigurationProperties({JwtProperties.class, OperatorProperties.class})
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtProperties jwtProperties;
    private final OperatorProperties operatorProperties;

    public SecurityConfig(JwtProperties jwtProperties, OperatorProperties operatorProperties) {
        this.jwtProperties = jwtProperties;
        this.operatorProperties = operatorProperties;
    }

    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> operatorConnector() {
        return factory -> {
            Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(operatorProperties.port());
            factory.addAdditionalConnectors(connector);
        };
    }

    @Bean
    @Order(1)
    public SecurityFilterChain operatorFilterChain(HttpSecurity http) throws Exception {
        int operatorPort = operatorProperties.port();
        NimbusJwtDecoder operatorTokens = decoder();
        operatorTokens.setJwtValidator(ServiceTokenValidators.operatorSession(jwtProperties.issuer()));
        return http
                .securityMatcher(request -> request.getLocalPort() == operatorPort)
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new OperatorAuthenticationFilter(operatorProperties.credential(), operatorTokens),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        // Creating a gym by hand is the server's: the console never does it.
                        .requestMatchers(HttpMethod.POST, "/operator/v1/tenants",
                                "/operator/v1/tenants/*/complete")
                                .hasRole(OperatorAuthenticationFilter.SERVER)
                        .requestMatchers(HttpMethod.PUT, "/operator/v1/tenants/*/owner")
                                .hasRole(OperatorAuthenticationFilter.SERVER)
                        .anyRequest().hasRole(OperatorAuthenticationFilter.OPERATOR))
                // One answer for whoever may not enter, as on every operator port.
                .exceptionHandling(e -> e.accessDeniedHandler(
                        (request, response, denied) -> response.setStatus(401)))
                .build();
    }

    /**
     * The tenant endpoints Auth calls before any session exists, each verified
     * as a service token from Auth.
     *
     * <p>Its own decoder, not a bean: Boot's resource server takes the single
     * {@link JwtDecoder} bean as the session decoder. Authorities come from the
     * token's {@code scope}, prefixed {@code SCOPE_} by Spring's default converter.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain internalTenantFilterChain(HttpSecurity http) throws Exception {
        NimbusJwtDecoder serviceTokens = decoder();
        serviceTokens.setJwtValidator(ServiceTokenValidators.serviceToken(jwtProperties.issuer()));
        return http
                .securityMatcher("/internal/v1/tenants", "/internal/v1/tenants/**")
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // Slug check first: "slug-check/status" must not be read as a gym's status.
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/slug-check/*")
                                .hasAuthority("SCOPE_organization:slug-check")
                        .requestMatchers(HttpMethod.POST, "/internal/v1/tenants")
                                .hasAuthority("SCOPE_organization:tenant-provision")
                        .requestMatchers(HttpMethod.POST, "/internal/v1/tenants/*/complete")
                                .hasAuthority("SCOPE_organization:tenant-complete")
                        .requestMatchers(HttpMethod.PUT, "/internal/v1/tenants/*/suspensions/*")
                                .hasAuthority("SCOPE_organization:tenant-suspension")
                        .requestMatchers(HttpMethod.DELETE, "/internal/v1/tenants/*/suspensions/*")
                                .hasAuthority("SCOPE_organization:tenant-suspension")
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/*/status")
                                .hasAuthority("SCOPE_organization:tenant-status")
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/by-slug/*")
                                .hasAuthority("SCOPE_organization:tenant-by-slug")
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/*/identity")
                                .hasAuthority("SCOPE_organization:tenant-identity")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.decoder(serviceTokens)))
                .build();
    }

    /**
     * Every branch of a gym, for Reporting: a service token naming the gym in
     * {@code X-Virtue-Tenant-Id}. The single branch ({@code /internal/v1/branches/{id}})
     * keeps the staff session and is not matched here.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain internalBranchListFilterChain(HttpSecurity http) throws Exception {
        NimbusJwtDecoder serviceTokens = decoder();
        serviceTokens.setJwtValidator(ServiceTokenValidators.serviceToken(jwtProperties.issuer()));
        return http
                .securityMatcher(request -> "GET".equals(request.getMethod())
                        && "/internal/v1/branches".equals(request.getRequestURI()))
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest()
                        .hasAuthority("SCOPE_organization:branches-list"))
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.decoder(serviceTokens)))
                // After authorization, so a caller without a token is told 401
                // rather than which header it forgot.
                .addFilterAfter(new InternalTenantHeaderFilter(), AuthorizationFilter.class)
                .build();
    }

    /**
     * The gym's name, currency and timezone: the one route a client session (013) may
     * also read, so the client area always names its gym (FR-025). No permission.
     */
    @Bean
    @Order(3)
    public SecurityFilterChain contextFilterChain(HttpSecurity http,
            TenantAuthenticationFilter tenantFilter) throws Exception {
        NimbusJwtDecoder sessions = decoder();
        sessions.setJwtValidator(ServiceTokenValidators.anySession());
        return http
                .securityMatcher(request -> "GET".equals(request.getMethod())
                        && "/api/v1/tenant/context".equals(request.getRequestURI()))
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(request -> cors()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.decoder(sessions)))
                .addFilterAfter(tenantFilter, BearerTokenAuthenticationFilter.class)
                .build();
    }

    private static CorsConfiguration cors() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOriginPatterns(List.of("*"));
        configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("*"));
        return configuration;
    }

    @Bean
    @Order(4)
    public SecurityFilterChain applicationFilterChain(HttpSecurity http,
            TenantAuthenticationFilter tenantFilter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(request -> cors()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/operator/**").denyAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authenticationConverter())))
                // After the bearer token is authenticated, not after the form
                // login filter, which a resource server chain does not contain:
                // anchoring there runs this before the token is verified and
                // leaves the tenant unset for every request.
                .addFilterAfter(tenantFilter, BearerTokenAuthenticationFilter.class)
                .build();
    }

    /** Verified locally, never by calling Auth, so an Auth outage cannot stop this service. */
    @Bean
    public JwtDecoder jwtDecoder() throws Exception {
        NimbusJwtDecoder sessions = decoder();
        sessions.setJwtValidator(ServiceTokenValidators.session());
        return sessions;
    }

    /** RS256 against Auth's key set, or the configured key in tests; validators are the caller's. */
    private NimbusJwtDecoder decoder() throws Exception {
        String jwksUri = jwtProperties.jwksUri();
        if (jwksUri != null && !jwksUri.isBlank()) {
            return NimbusJwtDecoder.withJwkSetUri(jwksUri).validateType(false).build();
        }
        String publicKey = jwtProperties.publicKey();
        if (publicKey == null || publicKey.isBlank()) {
            // Fail at startup rather than accept unverifiable tokens later.
            throw new IllegalStateException(
                    "No token verification key configured: set virtue.security.jwt.jwks-uri "
                            + "or virtue.security.jwt.public-key");
        }
        byte[] decoded = Base64.getDecoder().decode(publicKey
                .replace("-----BEGIN PUBLIC KEY-----", "")
                .replace("-----END PUBLIC KEY-----", "")
                .replaceAll("\s", ""));
        RSAPublicKey key = (RSAPublicKey) KeyFactory.getInstance("RSA")
                .generatePublic(new X509EncodedKeySpec(decoded));
        return NimbusJwtDecoder.withPublicKey(key).validateType(false).build();
    }

    private JwtAuthenticationConverter authenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(TokenClaims.PERMISSIONS);
        authorities.setAuthorityPrefix("");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
