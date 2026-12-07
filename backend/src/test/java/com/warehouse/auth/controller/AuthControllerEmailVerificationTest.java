package com.warehouse.auth.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.warehouse.auth.service.AuthService;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.security.JwtService;
import com.warehouse.security.RefreshTokenCookie;
import com.warehouse.security.RefreshTokenService;
import com.warehouse.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

class AuthControllerEmailVerificationTest {
    private static final String TOKEN = "A".repeat(43);

    @Test
    void openingVerificationLinkDoesNotConsumeToken() {
        AuthService authService = mock(AuthService.class);
        AuthController controller = controller(authService);

        var response = controller.emailVerificationPage(TOKEN);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue(response.getBody().contains("method=\"post\""));
        assertTrue(response.getBody().contains(TOKEN));
        assertEquals("same-origin", response.getHeaders().getFirst("Referrer-Policy"));
        assertEquals("no-store", response.getHeaders().getFirst("Cache-Control"));
        assertEquals("default-src 'none'; form-action 'self'; frame-ancestors 'none'",
                response.getHeaders().getFirst("Content-Security-Policy"));
        verifyNoInteractions(authService);
    }

    @Test
    void invalidTokenFromVerificationFormShowsBadRequestPage() {
        AuthService authService = mock(AuthService.class);
        doThrow(new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_OR_EXPIRED_VERIFICATION_TOKEN",
                        "Invalid token"))
                .when(authService)
                .verifyEmail(org.mockito.ArgumentMatchers.any());
        AuthController controller = controller(authService);

        var response = controller.verifyEmailFromLink(TOKEN);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertTrue(response.getBody().contains("Liên kết không hợp lệ"));
        verify(authService).verifyEmail(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void logoutRevokesRefreshTokenAndClearsItsCookie() {
        AuthService authService = mock(AuthService.class);
        RefreshTokenService refreshTokenService = mock(RefreshTokenService.class);
        RefreshTokenCookie refreshTokenCookie = mock(RefreshTokenCookie.class);
        AuthController controller = new AuthController(authService, mock(JwtService.class), refreshTokenService,
                refreshTokenCookie, mock(UserRepository.class));
        HttpServletResponse response = mock(HttpServletResponse.class);

        var result = controller.logout("refresh-token", response);

        assertEquals("Đăng xuất thành công", result.message());
        verify(refreshTokenService).revoke("refresh-token");
        verify(refreshTokenCookie).clear(response);
        verifyNoInteractions(authService);
    }

    private AuthController controller(AuthService authService) {
        return new AuthController(authService, mock(JwtService.class), mock(RefreshTokenService.class),
                mock(RefreshTokenCookie.class), mock(UserRepository.class));
    }
}
