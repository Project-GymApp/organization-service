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

public final class ServiceTokenValidators {

    public static final String AUDIENCE = "organization";

    private static final String TOKEN_USE = "token_use";

    private ServiceTokenValidators() {
    }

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

    public static OAuth2TokenValidator<Jwt> session() {
        return new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefault(),
                jwt -> !jwt.hasClaim(TOKEN_USE) && isUuid(jwt.getClaimAsString(TokenClaims.STAFF))
                        ? OAuth2TokenValidatorResult.success()
                        : OAuth2TokenValidatorResult.failure(
                                new OAuth2Error("invalid_token", "Not a staff session", null)));
    }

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
