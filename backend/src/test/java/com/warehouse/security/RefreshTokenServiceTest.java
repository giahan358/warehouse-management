package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class RefreshTokenServiceTest {
    @Mock
    private JdbcTemplate jdbcTemplate;

    private RefreshTokenService service;

    @BeforeEach
    void setUp() {
        service = new RefreshTokenService(jdbcTemplate, 14);
    }

    @Test
    void issueStoresOnlyHashAndReturnsTokenWithConfiguredLifetime() {
        RefreshTokenService.IssuedRefreshToken issued = service.issue(42L);

        assertEquals(43, issued.value().length());
        assertEquals(36, issued.familyId().length());
        assertEquals(Duration.ofDays(14), issued.maxAge());

        ArgumentCaptor<Object[]> args = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(anyString(), args.capture());
        assertEquals(42L, args.getValue()[0]);
        assertEquals(64, args.getValue()[1].toString().length());
        assertFalse(args.getValue()[1].equals(issued.value()));
        assertEquals(36, args.getValue()[2].toString().length());
    }

    @Test
    void constructorRejectsNonPositiveLifetime() {
        assertThrows(IllegalArgumentException.class, () -> new RefreshTokenService(jdbcTemplate, 0));
    }

    @Test
    void rotateReplacesValidTokenInItsExistingFamily() {
        String oldToken = "existing-refresh-token";
        when(jdbcTemplate.queryForMap(anyString(), any(Object[].class))).thenReturn(row(
                7L, "family-id", Timestamp.valueOf(LocalDateTime.now().plusDays(1)), null));

        RefreshTokenService.RefreshSession session = service.rotate(oldToken);

        assertEquals(42L, session.userId());
        assertEquals(Duration.ofDays(14), session.replacement().maxAge());
        assertEquals(43, session.replacement().value().length());
        verify(jdbcTemplate).update(
                eq("UPDATE auth_refresh_tokens SET revoked_at = CURRENT_TIMESTAMP WHERE id = ?"), eq(7L));
        ArgumentCaptor<Object[]> insertArgs = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate).update(
                eq("INSERT INTO auth_refresh_tokens (user_id, token_hash, family_id, expires_at, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)"),
                insertArgs.capture());
        assertEquals(42L, insertArgs.getValue()[0]);
        assertEquals("family-id", insertArgs.getValue()[2]);
    }

    @Test
    void rotateRejectsMissingTokensWithoutQueryingDatabase() {
        assertInvalidToken(() -> service.rotate(null));
        assertInvalidToken(() -> service.rotate("  "));
        verify(jdbcTemplate, never()).queryForMap(anyString(), any(Object[].class));
    }

    @Test
    void rotateRejectsUnknownToken() {
        when(jdbcTemplate.queryForMap(anyString(), any(Object[].class)))
                .thenThrow(new EmptyResultDataAccessException(1));

        assertInvalidToken(() -> service.rotate("unknown"));
    }

    @Test
    void rotateRevokesEntireFamilyWhenPresentedTokenWasAlreadyRevoked() {
        when(jdbcTemplate.queryForMap(anyString(), any(Object[].class))).thenReturn(row(
                7L,
                "compromised-family",
                Timestamp.valueOf(LocalDateTime.now().plusDays(1)),
                Timestamp.valueOf(LocalDateTime.now().minusMinutes(1))));

        assertInvalidToken(() -> service.rotate("replayed"));

        verify(jdbcTemplate).update(
                eq("UPDATE auth_refresh_tokens SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP) WHERE family_id = ?"),
                eq("compromised-family"));
        verify(jdbcTemplate, never()).update(
                eq("INSERT INTO auth_refresh_tokens (user_id, token_hash, family_id, expires_at, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)"),
                any(Object[].class));
    }

    @Test
    void rotateRevokesExpiredToken() {
        when(jdbcTemplate.queryForMap(anyString(), any(Object[].class))).thenReturn(row(
                9L, "expired-family", Timestamp.valueOf(LocalDateTime.now().minusSeconds(1)), null));

        assertInvalidToken(() -> service.rotate("expired"));

        verify(jdbcTemplate).update(
                eq("UPDATE auth_refresh_tokens SET revoked_at = CURRENT_TIMESTAMP WHERE id = ?"), eq(9L));
        verify(jdbcTemplate, never()).update(
                eq("INSERT INTO auth_refresh_tokens (user_id, token_hash, family_id, expires_at, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)"),
                any(Object[].class));
    }

    @Test
    void revokeIgnoresBlankValuesAndHashesNonBlankToken() {
        service.revoke(null);
        service.revoke(" ");
        verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));

        when(jdbcTemplate.queryForMap(anyString(), any(Object[].class)))
                .thenReturn(Map.of("family_id", "session-family"));
        service.revoke("token-to-revoke");

        verify(jdbcTemplate).update(
                eq("UPDATE auth_refresh_tokens SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP) WHERE family_id = ?"),
                eq("session-family"));
        ArgumentCaptor<Object> hash = ArgumentCaptor.forClass(Object.class);
        verify(jdbcTemplate).queryForMap(
                eq("SELECT family_id FROM auth_refresh_tokens WHERE token_hash = ? FOR UPDATE"), hash.capture());
        assertEquals(64, hash.getValue().toString().length());
        assertFalse(hash.getValue().equals("token-to-revoke"));
        assertEquals("warehouse_refresh_token", RefreshTokenService.cookieName());
    }

    @Test
    void revokeIgnoresUnknownSessions() {
        when(jdbcTemplate.queryForObject(anyString(), eq(Long.class), any(Object.class)))
                .thenThrow(new EmptyResultDataAccessException(1));
        service.revoke("unknown-session");
        verify(jdbcTemplate, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void sessionRequiresAnUnrevokedUnexpiredTokenForTheSameUser() {
        assertFalse(service.isSessionActive(null, "42"));
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq("family"), eq("42")))
                .thenReturn(1, 0);
        org.junit.jupiter.api.Assertions.assertTrue(service.isSessionActive("family", "42"));
        assertFalse(service.isSessionActive("family", "42"));
    }

    private Map<String, Object> row(Long id, String familyId, Timestamp expiresAt, Timestamp revokedAt) {
        Map<String, Object> row = new HashMap<>();
        row.put("id", id);
        row.put("user_id", 42L);
        row.put("family_id", familyId);
        row.put("expires_at", expiresAt);
        row.put("revoked_at", revokedAt);
        return row;
    }

    private void assertInvalidToken(Runnable action) {
        BusinessException exception = assertThrows(BusinessException.class, action::run);
        assertEquals("INVALID_REFRESH_TOKEN", exception.getCode());
    }
}
