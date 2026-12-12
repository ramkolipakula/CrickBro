package com.crickbro.support;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.ECDSASigner;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class JwtTestHelper {

    public static final String TEST_HS256_SECRET = "crickbro-test-hs256-signing-secret-32-bytes-min";
    public static final String TEST_ISSUER = "https://test.supabase.co/auth/v1";
    public static final UUID DEFAULT_USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    public static final UUID SECOND_USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");

    private JwtTestHelper() {
    }

    public static String bearerToken(UUID userId) {
        return "Bearer " + signHs256(userId, TEST_ISSUER, List.of("authenticated"), Instant.now().plusSeconds(3600));
    }

    public static String defaultBearerToken() {
        return bearerToken(DEFAULT_USER_ID);
    }

    public static String adminBearerToken(UUID userId) {
        return bearerTokenWithMetadata(userId, Map.of("role", "admin"), Map.of());
    }

    public static String spoofedUserMetadataAdminBearerToken(UUID userId) {
        return bearerTokenWithMetadata(userId, Map.of(), Map.of("role", "admin"));
    }

    public static String bearerTokenWithMetadata(
            UUID userId,
            Map<String, Object> appMetadata,
            Map<String, Object> userMetadata
    ) {
        try {
            JWTClaimsSet.Builder builder = baseClaims(
                    userId.toString(),
                    TEST_ISSUER,
                    List.of("authenticated"),
                    Instant.now().plusSeconds(3600)
            );
            if (appMetadata != null && !appMetadata.isEmpty()) {
                builder.claim("app_metadata", appMetadata);
            }
            if (userMetadata != null && !userMetadata.isEmpty()) {
                builder.claim("user_metadata", userMetadata);
            }
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), builder.build());
            jwt.sign(new MACSigner(TEST_HS256_SECRET.getBytes(StandardCharsets.UTF_8)));
            return "Bearer " + jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign test HS256 JWT with metadata", e);
        }
    }

    public static String signHs256(UUID userId, String issuer, List<String> audience, Instant expiresAt) {
        return signHs256Subject(userId.toString(), issuer, audience, expiresAt);
    }

    public static String signHs256Subject(String subject, String issuer, List<String> audience, Instant expiresAt) {
        try {
            JWTClaimsSet claims = baseClaims(subject, issuer, audience, expiresAt).build();
            SignedJWT jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            jwt.sign(new MACSigner(TEST_HS256_SECRET.getBytes(StandardCharsets.UTF_8)));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign test HS256 JWT", e);
        }
    }

    public static String signEs256(ECKey ecKey, String kid, UUID userId, String issuer, List<String> audience, Instant expiresAt) {
        try {
            JWTClaimsSet claims = baseClaims(userId.toString(), issuer, audience, expiresAt).build();
            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.ES256).keyID(kid).type(JOSEObjectType.JWT).build();
            SignedJWT jwt = new SignedJWT(header, claims);
            jwt.sign(new ECDSASigner(ecKey));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign test ES256 JWT", e);
        }
    }

    public static String signRs256(RSAKey rsaKey, String kid, UUID userId, String issuer, List<String> audience, Instant expiresAt) {
        try {
            JWTClaimsSet claims = baseClaims(userId.toString(), issuer, audience, expiresAt).build();
            JWSHeader header = new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(kid).type(JOSEObjectType.JWT).build();
            SignedJWT jwt = new SignedJWT(header, claims);
            jwt.sign(new RSASSASigner(rsaKey));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("Failed to sign test RS256 JWT", e);
        }
    }

    private static JWTClaimsSet.Builder baseClaims(String subject, String issuer, List<String> audience, Instant expiresAt) {
        Instant now = Instant.now();
        return new JWTClaimsSet.Builder()
                .subject(subject)
                .issuer(issuer)
                .audience(audience)
                .issueTime(Date.from(now))
                .notBeforeTime(Date.from(now.minusSeconds(5)))
                .expirationTime(Date.from(expiresAt))
                .claim("email", "user-" + subject + "@test.crickbro.app")
                .claim("role", "authenticated");
    }
}
