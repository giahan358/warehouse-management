package com.warehouse.auth.controller;

import com.warehouse.auth.dto.AuthUserResponse;
import com.warehouse.auth.dto.AuthTokenResponse;
import com.warehouse.auth.dto.DevLoginRequest;
import com.warehouse.auth.service.AuthService;
import com.warehouse.common.response.ApiResponse;
import com.warehouse.security.JwtService;
import com.warehouse.security.RefreshTokenCookie;
import com.warehouse.security.RefreshTokenService;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Profile("dev")
@RequestMapping("/api/v1/auth")
public class DevAuthController {
    private final AuthService authService;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;
    private final RefreshTokenCookie refreshTokenCookie;

    public DevAuthController(AuthService authService, JwtService jwtService, RefreshTokenService refreshTokenService, RefreshTokenCookie refreshTokenCookie) {
        this.authService = authService;
        this.jwtService = jwtService;
        this.refreshTokenService = refreshTokenService;
        this.refreshTokenCookie = refreshTokenCookie;
    }

    @PostMapping("/dev-login")
    public ApiResponse<AuthTokenResponse> devLogin(@Valid @RequestBody DevLoginRequest request, HttpServletResponse response) {
        AuthUserResponse user = authService.devLogin(request.email());
        refreshTokenCookie.write(response, refreshTokenService.issue(user.id()));
        return ApiResponse.success(jwtService.createToken(user), "Đăng nhập môi trường phát triển thành công");
    }
}
