package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;

class GoogleOAuth2UserServiceTest {
    private HttpServer userInfoServer;
    private UserRepository userRepository;
    private GoogleOAuth2UserService service;
    private String userInfoJson;

    @BeforeEach
    void startLocalUserInfoEndpoint() throws IOException {
        userRepository = mock(UserRepository.class);
        service = new GoogleOAuth2UserService(userRepository);
        userInfoServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        userInfoServer.createContext("/userinfo", exchange -> {
            byte[] body = userInfoJson.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });
        userInfoServer.start();
    }

    @AfterEach
    void stopLocalUserInfoEndpoint() {
        userInfoServer.stop(0);
    }

    @Test
    void createsVerifiedGoogleCustomerAndNormalizesEmail() {
        userInfoJson = """
                {"sub":"google-123","email":" New.User@Example.com ","email_verified":true,"name":"New User"}
                """;
        when(userRepository.findByEmailIgnoreCase("new.user@example.com")).thenReturn(Optional.empty());
        when(userRepository.save(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var googleUser = service.loadUser(userInfoRequest());

        assertEquals("google-123", googleUser.getName());
        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository, times(2)).save(captor.capture());
        User created = captor.getAllValues().get(1);
        assertEquals("new.user@example.com", created.getEmail());
        assertEquals(UserRole.CUSTOMER, created.getRole());
        assertEquals(UserStatus.ACTIVE, created.getStatus());
        assertEquals(LoginMethod.GOOGLE, created.getLoginMethod());
        assertEquals("google-123", created.getGoogleId());
        assertTrue(created.isEmailVerified());
    }

    @Test
    void rejectsGoogleSignInForInternalStaffAccount() {
        userInfoJson = """
                {"sub":"google-staff","email":"staff@example.com","email_verified":true,"name":"Staff"}
                """;
        User existing = new User();
        existing.setEmail("staff@example.com");
        existing.setRole(UserRole.WAREHOUSE_STAFF);
        existing.setStatus(UserStatus.ACTIVE);
        when(userRepository.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(existing));
        when(userRepository.save(existing)).thenReturn(existing);

        OAuth2AuthenticationException exception = assertThrows(
                OAuth2AuthenticationException.class,
                () -> service.loadUser(userInfoRequest()));

        assertEquals("google_customer_only", exception.getError().getErrorCode());
        assertEquals(UserRole.WAREHOUSE_STAFF, existing.getRole());
        assertEquals(null, existing.getGoogleId());
    }

    @Test
    void rejectsUnverifiedGoogleEmailBeforeLookingUpAnAccount() {
        userInfoJson = """
                {"sub":"google-123","email":"new@example.com","email_verified":false,"name":"New User"}
                """;

        OAuth2AuthenticationException exception = assertThrows(
                OAuth2AuthenticationException.class,
                () -> service.loadUser(userInfoRequest()));

        assertEquals("google_account_unverified", exception.getError().getErrorCode());
        verifyNoInteractions(userRepository);
    }

    @Test
    void rejectsGoogleIdentityConflictAndLockedAccount() {
        userInfoJson = """
                {"sub":"google-new","email":"staff@example.com","email_verified":true,"name":"Staff"}
                """;
        User linkedToAnotherGoogleAccount = new User();
        linkedToAnotherGoogleAccount.setRole(UserRole.CUSTOMER);
        linkedToAnotherGoogleAccount.setGoogleId("google-old");
        when(userRepository.findByEmailIgnoreCase("staff@example.com"))
                .thenReturn(Optional.of(linkedToAnotherGoogleAccount));

        OAuth2AuthenticationException conflict = assertThrows(
                OAuth2AuthenticationException.class,
                () -> service.loadUser(userInfoRequest()));
        assertEquals("google_account_link_conflict", conflict.getError().getErrorCode());

        User locked = new User();
        locked.setEmail("staff@example.com");
        locked.setRole(UserRole.CUSTOMER);
        locked.setGoogleId("google-new");
        locked.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(locked));
        when(userRepository.save(locked)).thenReturn(locked);

        OAuth2AuthenticationException lockedException = assertThrows(
                OAuth2AuthenticationException.class,
                () -> service.loadUser(userInfoRequest()));
        assertEquals("account_locked", lockedException.getError().getErrorCode());
        assertNotNull(locked.getGoogleId());
    }

    private OAuth2UserRequest userInfoRequest() {
        ClientRegistration registration = ClientRegistration.withRegistrationId("google")
                .clientId("test-client")
                .clientSecret("test-secret")
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri("http://localhost/callback")
                .authorizationUri("http://localhost/authorize")
                .tokenUri("http://localhost/token")
                .userInfoUri("http://127.0.0.1:" + userInfoServer.getAddress().getPort() + "/userinfo")
                .userNameAttributeName("sub")
                .scope("openid", "email", "profile")
                .clientName("Google")
                .build();
        OAuth2AccessToken accessToken = new OAuth2AccessToken(
                OAuth2AccessToken.TokenType.BEARER,
                "local-test-token",
                Instant.now().minusSeconds(1),
                Instant.now().plusSeconds(60),
                Set.of("openid", "email", "profile"));
        return new OAuth2UserRequest(registration, accessToken);
    }
}
