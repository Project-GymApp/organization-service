package com.virtue.organization.support;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class TestTokens {

    private static final KeyPair KEY_PAIR = generateKeyPair();

    private TestTokens() {
    }

    public static String publicKeyBase64() {
        return Base64.getEncoder().encodeToString(KEY_PAIR.getPublic().getEncoded());
    }

    public static String forStaff(UUID tenantId, UUID staffId, String... permissions) {
        return sign(tenantId, staffId, List.of(permissions));
    }

    public static String withoutPermissions(UUID tenantId) {
        return sign(tenantId, UUID.randomUUID(), List.of());
    }

    public static String forClient(UUID tenantId, UUID clientId) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer("virtue-auth")
                    .subject(UUID.randomUUID().toString())
                    .claim("tenant", tenantId.toString())
                    .claim("client", clientId.toString())
                    .jwtID(UUID.randomUUID().toString())
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(600)))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not mint a test token", e);
        }
    }

    public static final String[] ALL_SCOPES = {"organization:tenant-status",
            "organization:tenant-by-slug", "organization:tenant-identity", "organization:branches-list",
            "organization:public-page", "organization:configuration-read"};

    public static String serviceBearer() {
        return "Bearer " + forService("organization", 300, ALL_SCOPES);
    }

    public static String forService(String audience, long secondsToLive, String... scopes) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer("virtue-auth")
                    .subject("auth")
                    .audience(audience)
                    .claim("scope", String.join(" ", scopes))
                    .claim("token_use", "service")
                    .jwtID(UUID.randomUUID().toString())
                    .issueTime(Date.from(now.minusSeconds(Math.max(0, -secondsToLive) + 300)))
                    .expirationTime(Date.from(now.plusSeconds(secondsToLive)))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .type(new JOSEObjectType("svc+jwt")).build(), claims);
            jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not mint a test service token", e);
        }
    }

    public static String forOperator(UUID operatorId) {
        return forOperator(operatorId, 45, Map.of());
    }

    public static String forOperator(UUID operatorId, long secondsToLive, Map<String, Object> changes) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet.Builder claims = new JWTClaimsSet.Builder()
                    .issuer("virtue-auth")
                    .audience("virtue-console")
                    .subject(operatorId.toString())
                    .claim("sid", UUID.randomUUID().toString())
                    .claim("token_use", "operator")
                    .jwtID(UUID.randomUUID().toString())
                    .issueTime(Date.from(now.plusSeconds(secondsToLive - 45)))
                    .expirationTime(Date.from(now.plusSeconds(secondsToLive)));
            changes.forEach((name, value) -> claims.claim(name, "".equals(value) ? null : value));
            claims.claim("typ", null);
            SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .type(new JOSEObjectType((String) changes.getOrDefault("typ", "op+jwt"))).build(),
                    claims.build());
            jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not mint a test operator token", e);
        }
    }

    private static String sign(UUID tenantId, UUID staffId, List<String> permissions) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                    .issuer("virtue-auth")
                    .subject(UUID.randomUUID().toString())
                    .claim("tenant", tenantId == null ? null : tenantId.toString())
                    .claim("staff", staffId.toString())
                    .claim("perms", permissions)
                    .jwtID(UUID.randomUUID().toString())
                    .issueTime(Date.from(now))
                    .expirationTime(Date.from(now.plusSeconds(600)))
                    .build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.RS256), claims);
            jwt.sign(new RSASSASigner((RSAPrivateKey) KEY_PAIR.getPrivate()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Could not mint a test token", e);
        }
    }

    private static KeyPair generateKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException("Could not generate a test key pair", e);
        }
    }

    public static RSAPublicKey publicKey() {
        return (RSAPublicKey) KEY_PAIR.getPublic();
    }
}
