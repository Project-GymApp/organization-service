package com.virtue.organization.security;

import java.security.KeyFactory;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import org.apache.catalina.connector.Connector;
import org.springframework.beans.factory.annotation.Value;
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

@Configuration
@EnableConfigurationProperties({JwtProperties.class, OperatorProperties.class})
@EnableMethodSecurity
public class SecurityConfig {

    private static final Set<String> ANY_SESSION = Set.of("/api/v1/tenant/context", "/api/v1/page-gym");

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
                        .requestMatchers(HttpMethod.POST, "/operator/v1/tenants",
                                "/operator/v1/tenants/*/complete")
                                .hasRole(OperatorAuthenticationFilter.SERVER)
                        .requestMatchers(HttpMethod.PUT, "/operator/v1/tenants/*/owner")
                                .hasRole(OperatorAuthenticationFilter.SERVER)
                        .anyRequest().hasRole(OperatorAuthenticationFilter.OPERATOR))
                .exceptionHandling(e -> e.accessDeniedHandler(
                        (request, response, denied) -> response.setStatus(401)))
                .build();
    }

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
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/by-slug/*/page")
                                .hasAuthority("SCOPE_organization:public-page")
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/*/configuration")
                                .hasAuthority("SCOPE_organization:configuration-read")
                        .requestMatchers(HttpMethod.GET, "/internal/v1/tenants/*/identity")
                                .hasAuthority("SCOPE_organization:tenant-identity")
                        .anyRequest().denyAll())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> jwt.decoder(serviceTokens)))
                .build();
    }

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
                .addFilterAfter(new InternalTenantHeaderFilter(), AuthorizationFilter.class)
                .build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain publicFilterChain(HttpSecurity http, SourceAddress address,
            @Value("${virtue.public.reads-per-source-hour}") int readsPerHour) throws Exception {
        return http
                .securityMatcher("/public/v1/**")
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new PublicReadLimitFilter(address, readsPerHour), AuthorizationFilter.class)
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.GET, "/public/v1/**").permitAll()
                        .anyRequest().denyAll())
                .build();
    }

    @Bean
    @Order(3)
    public SecurityFilterChain contextFilterChain(HttpSecurity http,
            TenantAuthenticationFilter tenantFilter) throws Exception {
        NimbusJwtDecoder sessions = decoder();
        sessions.setJwtValidator(ServiceTokenValidators.anySession());
        return http
                .securityMatcher(request -> "GET".equals(request.getMethod())
                        && ANY_SESSION.contains(request.getRequestURI()))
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
                .addFilterAfter(tenantFilter, BearerTokenAuthenticationFilter.class)
                .build();
    }

    @Bean
    public JwtDecoder jwtDecoder() throws Exception {
        NimbusJwtDecoder sessions = decoder();
        sessions.setJwtValidator(ServiceTokenValidators.session());
        return sessions;
    }

    private NimbusJwtDecoder decoder() throws Exception {
        String jwksUri = jwtProperties.jwksUri();
        if (jwksUri != null && !jwksUri.isBlank()) {
            return NimbusJwtDecoder.withJwkSetUri(jwksUri).validateType(false).build();
        }
        String publicKey = jwtProperties.publicKey();
        if (publicKey == null || publicKey.isBlank()) {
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
