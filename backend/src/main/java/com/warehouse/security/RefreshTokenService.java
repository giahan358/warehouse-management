package com.warehouse.security;

import com.warehouse.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenService {
    private static final String COOKIE_NAME = "warehouse_refresh_token";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final JdbcTemplate jdbcTemplate;
    private final long ttlDays;

    public RefreshTokenService(
            JdbcTemplate jdbcTemplate,
            @Value("${app.refresh-token.ttl-days:14}") long ttlDays) {
        if (ttlDays < 1) throw new IllegalArgumentException("REFRESH_TOKEN_TTL_DAYS must be positive");
        this.jdbcTemplate = jdbcTemplate;
        this.ttlDays = ttlDays;
    }

    public static String cookieName() { return COOKIE_NAME; }

    @Transactional
    public IssuedRefreshToken issue(Long userId) {
        return create(userId, UUID.randomUUID().toString());
    }

    @Transactional(noRollbackFor = BusinessException.class)
    public RefreshSession rotate(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) throw invalidToken();
        Map<String, Object> row;
        try {
            lockTokenOwner(rawToken);
            row = jdbcTemplate.queryForMap(
                    "SELECT id, user_id, family_id, expires_at, revoked_at FROM auth_refresh_tokens WHERE token_hash = ? FOR UPDATE",
                    hash(rawToken));
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw invalidToken();
        }
        Long id = ((Number) row.get("id")).longValue();
        Long userId = ((Number) row.get("user_id")).longValue();
        String familyId = String.valueOf(row.get("family_id"));
        LocalDateTime expiresAt = readExpiry(row.get("expires_at"));
        if (row.get("revoked_at") != null) {
            jdbcTemplate.update("UPDATE auth_refresh_tokens SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP) WHERE family_id = ?", familyId);
            throw invalidToken();
        }
        if (!expiresAt.isAfter(LocalDateTime.now())) {
            jdbcTemplate.update("UPDATE auth_refresh_tokens SET revoked_at = CURRENT_TIMESTAMP WHERE id = ?", id);
            throw invalidToken();
        }
        jdbcTemplate.update("UPDATE auth_refresh_tokens SET revoked_at = CURRENT_TIMESTAMP WHERE id = ?", id);
        IssuedRefreshToken replacement = create(userId, familyId);
        return new RefreshSession(userId, replacement);
    }

    @Transactional
    public void revoke(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) return;
        try {
            lockTokenOwner(rawToken);
            Map<String, Object> row = jdbcTemplate.queryForMap(
                    "SELECT family_id FROM auth_refresh_tokens WHERE token_hash = ? FOR UPDATE", hash(rawToken));
            jdbcTemplate.update("UPDATE auth_refresh_tokens SET revoked_at = COALESCE(revoked_at, CURRENT_TIMESTAMP) WHERE family_id = ?",
                    row.get("family_id"));
        } catch (org.springframework.dao.EmptyResultDataAccessException ignored) {
            // Logging out an unknown or already removed session is idempotent.
        }
    }

    private void lockTokenOwner(String rawToken) {
        // Serialize refresh and logout before either operation locks a token row.
        Long userId = jdbcTemplate.queryForObject(
                "SELECT user_id FROM auth_refresh_tokens WHERE token_hash = ?", Long.class, hash(rawToken));
        jdbcTemplate.queryForObject("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, userId);
    }

    public boolean isSessionActive(String familyId, String userId) {
        if (familyId == null || familyId.isBlank()) return false;
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM auth_refresh_tokens WHERE family_id = ? AND user_id = ? AND revoked_at IS NULL AND expires_at > CURRENT_TIMESTAMP",
                Integer.class, familyId, userId);
        return count != null && count > 0;
    }

    private IssuedRefreshToken create(Long userId, String familyId) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime expiresAt = LocalDateTime.now().plusDays(ttlDays);
        jdbcTemplate.update(
                "INSERT INTO auth_refresh_tokens (user_id, token_hash, family_id, expires_at, created_at) VALUES (?, ?, ?, ?, CURRENT_TIMESTAMP)",
                userId, hash(raw), familyId, expiresAt);
        return new IssuedRefreshToken(raw, Duration.ofDays(ttlDays), familyId);
    }

    private String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private LocalDateTime readExpiry(Object value) {
        // MySQL DATETIME can be returned as LocalDateTime or Timestamp,
        // depending on the JDBC driver. Both represent the stored local time.
        if (value instanceof LocalDateTime dateTime) return dateTime;
        if (value instanceof java.sql.Timestamp timestamp) return timestamp.toLocalDateTime();
        throw invalidToken();
    }

    private BusinessException invalidToken() {
        return new BusinessException(HttpStatus.UNAUTHORIZED, "INVALID_REFRESH_TOKEN", "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại.");
    }

    public record IssuedRefreshToken(String value, Duration maxAge, String familyId) {
        public IssuedRefreshToken(String value, Duration maxAge) {
            this(value, maxAge, null);
        }
    }
    public record RefreshSession(Long userId, IssuedRefreshToken replacement) {}
}
