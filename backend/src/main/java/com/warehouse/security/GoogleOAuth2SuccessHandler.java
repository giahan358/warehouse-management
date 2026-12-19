package com.warehouse.security;

import com.warehouse.auth.dto.AuthUserResponse;
import com.warehouse.auth.service.AuthService;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.stereotype.Component;

@Component
public class GoogleOAuth2SuccessHandler implements AuthenticationSuccessHandler {
    private final AuthService authService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookie refreshTokenCookie;
    private final String frontendBaseUrl;

    public GoogleOAuth2SuccessHandler(
            AuthService authService,
            JwtService jwtService,
            RefreshTokenService refreshTokenService,
            RefreshTokenCookie refreshTokenCookie,
            @Value("${app.frontend.base-url:http://localhost:5173}") String frontendBaseUrl) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.refreshTokenCookie = refreshTokenCookie;
        this.frontendBaseUrl = frontendBaseUrl.replaceAll("/+$", "");
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest request,
            HttpServletResponse response,
            Authentication authentication) throws IOException, ServletException {
        if (!(authentication instanceof OAuth2AuthenticationToken oauth
                && oauth.getPrincipal().getAttribute("email") instanceof String email)) {
            throw new ServletException("Google OAuth2 did not provide an email");
        }
        AuthUserResponse user = authService.getCurrentUser(email);
        if (user.role() != com.warehouse.common.enums.UserRole.CUSTOMER) {
            throw new ServletException("Google OAuth is available for Customer accounts only");
        }
        var refreshToken = refreshTokenService.issue(user.id());
        String token = jwtService.createToken(user, refreshToken.familyId()).accessToken();
        refreshTokenCookie.write(response, refreshToken);
        response.sendRedirect(frontendBaseUrl + "/customer/overview#access_token=" + token);
    }
}
