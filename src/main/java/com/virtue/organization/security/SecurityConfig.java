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
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.authentication.JwtGrantedAuthoritiesConverter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;

/**
 * Two surfaces on two ports.
 *
 * <p>The application port serves the tenant-facing and service-to-service APIs
 * and requires a verified staff token. The operator port serves provisioning and
 * suspension, takes a static credential, and refuses staff tokens outright.
 *
 * <p>Separate ports rather than a path prefix: it makes "not publicly exposed"
 * an infrastructure decision, so one misconfigured route cannot put tenant
 * provisioning on the internet.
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

    /** Adds the operator connector alongside the application's own. */
    @Bean
    public WebServerFactoryCustomizer<TomcatServletWebServerFactory> operatorConnector() {
        return factory -> {
            Connector connector = new Connector(TomcatServletWebServerFactory.DEFAULT_PROTOCOL);
            connector.setPort(operatorProperties.port());
            factory.addAdditionalConnectors(connector);
        };
    }

    /**
     * Operator port. Ordered first and matched on the local port, so a request
     * arriving on the application port never reaches these rules.
     */
    @Bean
    @Order(1)
    public SecurityFilterChain operatorFilterChain(HttpSecurity http) throws Exception {
        int operatorPort = operatorProperties.port();
        return http
                .securityMatcher(request -> request.getLocalPort() == operatorPort)
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .addFilterBefore(new OperatorAuthenticationFilter(operatorProperties.credential()),
                        UsernamePasswordAuthenticationFilter.class)
                .authorizeHttpRequests(auth -> auth.anyRequest().hasRole("OPERATOR"))
                .build();
    }

    /**
     * Application port. Every request needs a verified token; the operator paths
     * are explicitly unreachable here, so the separation cannot be undone by a
     * routing mistake.
     */
    @Bean
    @Order(2)
    public SecurityFilterChain applicationFilterChain(HttpSecurity http,
            TenantAuthenticationFilter tenantFilter) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .cors(cors -> cors.configurationSource(request -> {
                    CorsConfiguration configuration = new CorsConfiguration();
                    configuration.setAllowedOriginPatterns(List.of("*"));
                    configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "OPTIONS"));
                    configuration.setAllowedHeaders(List.of("*"));
                    return configuration;
                }))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/operator/**").denyAll()
                        .requestMatchers("/actuator/health/**").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(authenticationConverter())))
                .addFilterAfter(tenantFilter, UsernamePasswordAuthenticationFilter.class)
                .build();
    }

    /**
     * Verifies tokens locally against a configured key. This service never calls
     * Auth to authorize a request (001 FR-223), so an Auth outage cannot stop it
     * serving. When Auth ships, set the JWKS URI and nothing else changes.
     */
    @Bean
    public JwtDecoder jwtDecoder() throws Exception {
        String jwksUri = jwtProperties.jwksUri();
        if (jwksUri != null && !jwksUri.isBlank()) {
            return NimbusJwtDecoder.withJwkSetUri(jwksUri).build();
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
        return NimbusJwtDecoder.withPublicKey(key).build();
    }

    /** Maps the {@code perms} claim to authorities so each operation can check its own. */
    private JwtAuthenticationConverter authenticationConverter() {
        JwtGrantedAuthoritiesConverter authorities = new JwtGrantedAuthoritiesConverter();
        authorities.setAuthoritiesClaimName(TokenClaims.PERMISSIONS);
        authorities.setAuthorityPrefix("");
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(authorities);
        return converter;
    }
}
