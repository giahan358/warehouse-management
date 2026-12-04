package com.warehouse.email.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.EmailNotificationStatus;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.response.PageResponse;
import com.warehouse.email.dto.EmailNotificationResponse;
import com.warehouse.email.service.EmailService;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import com.warehouse.auth.dto.AuthUserResponse;
import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.security.JwtService;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-that-is-long-enough-for-hs256",
        "app.google.oauth-enabled=false"
})
@AutoConfigureMockMvc
class EmailNotificationControllerSecurityTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private EmailService emailService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private CustomerRepository customerRepository;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private JwtService jwtService;
    private String staffEmail;
    private Long staffId;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", EmailNotificationControllerSecurityTest::testDatabaseUrl);
        registry.add("spring.datasource.username", () -> System.getProperty("mysql.integration.username", "root"));
        registry.add("spring.datasource.password", () -> System.getProperty("mysql.integration.password", ""));
    }

    private static String testDatabaseUrl() {
        String url = System.getProperty("mysql.integration.url");
        if (url == null || !url.contains("warehouse_db_test")) {
            throw new IllegalStateException("BE2 controller tests must use warehouse_db_test");
        }
        return url;
    }

    @BeforeEach
    void createStaffAccount() {
        staffEmail = "email-security-" + UUID.randomUUID() + "@example.test";
        jdbc.update(
                """
                INSERT INTO users (full_name, email, login_method, role, status, email_verified, created_at)
                VALUES (?, ?, 'EMAIL', 'WAREHOUSE_STAFF', 'ACTIVE', TRUE, ?)
                """,
                "Email security test",
                staffEmail,
                LocalDateTime.now());
        staffId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, staffEmail);
    }

    @AfterEach
    void removeStaffAccount() {
        if (staffEmail != null) {
            jdbc.update("DELETE FROM users WHERE email = ?", staffEmail);
        }
    }

    @Test
    void warehouseStaffCanListTheirScopedEmailHistory() throws Exception {
        when(emailService.getHistory(eq("staff@example.com"), eq("WAREHOUSE_STAFF"), isNull(),
                isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 10, 0, 0));

        mvc.perform(get("/api/v1/email-notifications")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        verify(emailService).getHistory(eq("staff@example.com"), eq("WAREHOUSE_STAFF"), isNull(),
                isNull(), isNull(), any(Pageable.class));
    }
    void warehouseStaffCanListScopedEmailHistoryWithSessionPrincipal() throws Exception {
        String token = jwtService.createToken(new AuthUserResponse(
                staffId,
                "Email security test",
                staffEmail,
                null,
                UserRole.WAREHOUSE_STAFF,
                UserStatus.ACTIVE,
                LoginMethod.EMAIL,
                true,
                null,
                null,
                null,
                false)).accessToken();

        mvc.perform(get("/api/v1/email-notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void customerCannotManuallySendOutboundNotification() throws Exception {
        mvc.perform(post("/api/v1/email-notifications/outbound-orders/21/send")
                        .with(authenticatedAs(UserRole.CUSTOMER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = UserRole.class, names = {"ADMIN", "WAREHOUSE_STAFF"})
    void internalUserCanSendOutboundNotificationAndReceivesSuccessEnvelope(UserRole role) throws Exception {
        EmailNotificationResponse notification = notification(31L, EmailNotificationStatus.SENT);
        when(emailService.sendOutboundOrderManually(21L, "admin@example.com")).thenReturn(notification);

        mvc.perform(post("/api/v1/email-notifications/outbound-orders/21/send")
                        .with(principal(role, "admin@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.id").value(31))
                .andExpect(jsonPath("$.data.status").value("SENT"));

        verify(emailService).sendOutboundOrderManually(21L, "admin@example.com");
    }

    @Test
    void customerEmailHistoryPassesAuthenticatedIdentityAndFiltersToService() throws Exception {
        stubCustomerProfile();
        when(emailService.getHistory(eq("customer@example.com"), eq("CUSTOMER"), eq("SENT"),
                eq(99L), eq(21L), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(notification(31L, EmailNotificationStatus.SENT)), 0, 10, 1, 1));

        mvc.perform(get("/api/v1/email-notifications")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .param("status", "SENT")
                        .param("customerId", "99")
                        .param("outboundOrderId", "21"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.content[0].id").value(31))
                .andExpect(jsonPath("$.data.totalElements").value(1));

        verify(emailService).getHistory(eq("customer@example.com"), eq("CUSTOMER"), eq("SENT"),
                eq(99L), eq(21L), any(Pageable.class));
    }

    @Test
    void administratorCanReadNotificationAndSendValidatedTestEmail() throws Exception {
        when(emailService.getById(31L, "admin@example.com", "ADMIN"))
                .thenReturn(notification(31L, EmailNotificationStatus.SENT));

        mvc.perform(get("/api/v1/email-notifications/31")
                        .with(principal(UserRole.ADMIN, "admin@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.recipientEmail").value("customer@example.com"));

        mvc.perform(post("/api/v1/email-notifications/test")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType("application/json")
                        .content("{\"recipientEmail\":\"test@example.com\"}"))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.success").value(true));
        verify(emailService).sendTestEmail("test@example.com");
    }

    @Test
    void invalidTestEmailIsRejectedBeforeServiceCall() throws Exception {
        mvc.perform(post("/api/v1/email-notifications/test")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType("application/json")
                        .content("{\"recipientEmail\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    private EmailNotificationResponse notification(Long id, EmailNotificationStatus status) {
        return new EmailNotificationResponse(id, 7L, 21L, 3L, "customer@example.com", "Subject",
                "Body", status, null, LocalDateTime.now(), LocalDateTime.now());
    }

    private void stubCustomerProfile() {
        User user = new User();
        user.setId(7L);
        when(userRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.existsByUserId(7L)).thenReturn(true);
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor principal(UserRole role, String email) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(email, role), "test",
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedAs(UserRole role) {
        return user("be2-test-user").roles(role.name());
    }
}
