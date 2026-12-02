package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

class RefreshTokenCookieTest {
    @Test
    void writesHttpOnlySameSiteCookieWithConfiguredSecureFlagAndAuthPath() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefreshTokenCookie cookie = new RefreshTokenCookie(true);

        cookie.write(response, new RefreshTokenService.IssuedRefreshToken("opaque-token", java.time.Duration.ofDays(3)));

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("warehouse_refresh_token=opaque-token"));
        assertTrue(header.contains("Path=/api/v1/auth"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("Secure"));
        assertTrue(header.contains("SameSite=Lax"));
        assertTrue(header.contains("Max-Age=259200"));
    }

    @Test
    void clearsRefreshCookieAtTheSamePath() {
        MockHttpServletResponse response = new MockHttpServletResponse();
        RefreshTokenCookie cookie = new RefreshTokenCookie(false);

        cookie.clear(response);

        String header = response.getHeader("Set-Cookie");
        assertTrue(header.contains("warehouse_refresh_token="));
        assertTrue(header.contains("Path=/api/v1/auth"));
        assertTrue(header.contains("HttpOnly"));
        assertTrue(header.contains("SameSite=Lax"));
        assertTrue(header.contains("Max-Age=0"));
    }
}
