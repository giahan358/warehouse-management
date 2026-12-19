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
    void springUsesSessionAwareDecoder() {
        try (var context = new org.springframework.context.annotation.AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                    new org.springframework.core.env.MapPropertySource("test", java.util.Map.of("app.jwt.secret", SECRET)));
            context.registerBean(RefreshTokenService.class, () -> org.mockito.Mockito.mock(RefreshTokenService.class));
            context.registerBean(com.warehouse.user.repository.UserRepository.class,
                    () -> org.mockito.Mockito.mock(com.warehouse.user.repository.UserRepository.class));
            context.register(JwtConfiguration.class);
            context.refresh();
            String token = encode(context.getBean(JwtEncoder.class), Instant.now().plusSeconds(60));
            assertThrows(JwtException.class, () -> context.getBean(JwtDecoder.class).decode(token));
        }
    }

    @Test
    void sessionValidatorRejectsAccessTokenAfterItsSessionIsRevoked() {
        JwtConfiguration configuration = new JwtConfiguration();
        SecretKey secretKey = configuration.jwtSecretKey(SECRET);
        RefreshTokenService sessions = org.mockito.Mockito.mock(RefreshTokenService.class);
        org.mockito.Mockito.when(sessions.isSessionActive("session-family", "42")).thenReturn(true, false);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(ISSUER).issuedAt(Instant.now()).expiresAt(Instant.now().plusSeconds(60))
                .subject("42").claim("role", "CUSTOMER").claim("sid", "session-family").build();
        String token = configuration.jwtEncoder(secretKey).encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        JwtDecoder decoder = configuration.jwtDecoder(secretKey, ISSUER, sessions);
        assertEquals("42", decoder.decode(token).getSubject());
        assertThrows(JwtException.class, () -> decoder.decode(token));
    }

    @Test
    void sessionValidatorRejectsLegacyTokensWithoutSessionId() {
        JwtConfiguration configuration = new JwtConfiguration();
        SecretKey secretKey = configuration.jwtSecretKey(SECRET);
        RefreshTokenService sessions = org.mockito.Mockito.mock(RefreshTokenService.class);
        String token = encode(configuration.jwtEncoder(secretKey), Instant.now().plusSeconds(60));
        assertThrows(JwtException.class, () -> configuration.jwtDecoder(secretKey, ISSUER, sessions).decode(token));
    }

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
