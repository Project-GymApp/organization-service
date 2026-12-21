package com.virtue.organization.security;

import java.time.Duration;
import java.util.stream.Stream;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtClaimValidator;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.JwtTypeValidator;
import org.springframework.security.oauth2.jwt.JwtValidators;

/**
 * What makes a token a service token for this service, what makes one a staff
 * session, and what makes one an operator's. None is ever taken for another.
 */
public final class ServiceTokenValidators {

    /** This service's id: the {@code aud} every service token for it carries. */
    public static final String AUDIENCE = "organization";

    private static final String TOKEN_USE = "token_use";

    private ServiceTokenValidators() {
    }

    /** typ, issuer, token_use, audience, expiry with 30 s of skew. */
    public static OAuth2TokenValidator<Jwt> serviceToken(String issuer) {
        JwtTypeValidator type = new JwtTypeValidator("svc+jwt");
        type.setAllowEmpty(false);
        return new DelegatingOAuth2TokenValidator<>(
                type,
                new JwtTimestampValidator(Duration.ofSeconds(30)),
                new JwtIssuerValidator(issuer),
                new JwtClaimValidator<String>(TOKEN_USE, "service"::equals),
                new JwtAudienceValidator(AUDIENCE));
    }

    /**
     * An operator's token from Virtue's console (015): it lasts 45 seconds, so 10 of
     * skew, and it carries nothing of a gym's session or of a service.
     */
    public static OAuth2TokenValidator<Jwt> operatorSession(String issuer) {
        JwtTypeValidator type = new JwtTypeValidator("op+jwt");
        type.setAllowEmpty(false);
        return new DelegatingOAuth2TokenValidator<>(
                type,
                new JwtTimestampValidator(Duration.ofSeconds(10)),
                new JwtIssuerValidator(issuer),
                new JwtClaimValidator<String>(TOKEN_USE, "operator"::equals),
                new JwtAudienceValidator("virtue-console"),
                jwt -> jwt.getExpiresAt() != null && isUuid(jwt.getSubject())
                        && isUuid(jwt.getClaimAsString("sid"))
                        && Stream.of(TokenClaims.TENANT, TokenClaims.STAFF, TokenClaims.CLIENT,
                                TokenClaims.PERMISSIONS, "scope").noneMatch(jwt::hasClaim)
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(
                                new OAuth2Error("invalid_token", "Not an operator's token", null)));
    }

    /**
     * Spring's defaults, no {@code token_use} (a session never carries one), and a
     * {@code staff} claim: a client session (013 R-902) is not a staff session.
     */
    public static OAuth2TokenValidator<Jwt> session() {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                jwt -> !jwt.hasClaim(TOKEN_USE) && isUuid(jwt.getClaimAsString(TokenClaims.STAFF))
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(
                                new OAuth2Error("invalid_token", "Not a staff session", null)));
    }

    /**
     * A staff session, or a client session (013): a {@code client} claim and no
     * {@code staff}, {@code perms} or {@code token_use}. Only for what a client may read.
     */
    public static OAuth2TokenValidator<Jwt> anySession() {
        OAuth2TokenValidator<Jwt> staff = session();
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                jwt -> {
                    boolean client = !jwt.hasClaim(TOKEN_USE) && !jwt.hasClaim(TokenClaims.STAFF)
                            && !jwt.hasClaim(TokenClaims.PERMISSIONS)
                            && isUuid(jwt.getClaimAsString(TokenClaims.CLIENT));
                    return client ? OAuth2TokenValidatorResult.success() : staff.validate(jwt);
                });
    }

    private static boolean isUuid(String value) {
        if (value == null) {
            return false;
        }
        try {
            java.util.UUID.fromString(value);
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
