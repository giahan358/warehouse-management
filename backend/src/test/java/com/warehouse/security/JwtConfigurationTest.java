package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.time.Instant;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtException;

class JwtConfigurationTest {
    private static final String SECRET = "a-test-secret-long-enough-for-hs256";
    private static final String ISSUER = "warehouse-api";

    @Test
    void acceptsValidTokenAndRejectsTokenSignedWithAnotherKey() {
        JwtConfiguration configuration = new JwtConfiguration();
        SecretKey secretKey = configuration.jwtSecretKey(SECRET);
        JwtEncoder encoder = configuration.jwtEncoder(secretKey);
        String token = encode(encoder, Instant.now().plusSeconds(60));

        Jwt decoded = configuration.jwtDecoder(secretKey, ISSUER).decode(token);
        assertEquals("42", decoded.getSubject());
        assertEquals("CUSTOMER", decoded.getClaimAsString("role"));

        SecretKey otherKey = configuration.jwtSecretKey("a-different-test-secret-long-enough");
        JwtDecoder wrongKeyDecoder = configuration.jwtDecoder(otherKey, ISSUER);
        assertThrows(JwtException.class, () -> wrongKeyDecoder.decode(token));
    }

    @Test
    void rejectsExpiredToken() {
        JwtConfiguration configuration = new JwtConfiguration();
        SecretKey secretKey = configuration.jwtSecretKey(SECRET);
        String token = encode(
                configuration.jwtEncoder(secretKey),
                Instant.now().minusSeconds(60));

        JwtDecoder decoder = configuration.jwtDecoder(secretKey, ISSUER);
        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    private String encode(JwtEncoder encoder, Instant expiresAt) {
        Instant issuedAt = Instant.now().minusSeconds(120);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .subject("42")
                .claim("role", "CUSTOMER")
                .build();
        return encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                claims)).getTokenValue();
    }
}
