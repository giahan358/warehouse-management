package com.warehouse.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.warehouse.auth.dto.RegisterRequest;
import com.warehouse.auth.dto.ResendEmailVerificationRequest;
import com.warehouse.auth.dto.SetupPasswordRequest;
import com.warehouse.auth.dto.VerifyEmailRequest;
import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.user.service.AccountInvitationService;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

class AuthServiceCoverageTest {
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final AccountInvitationService invitationService = mock(AccountInvitationService.class);
    private final EmailVerificationService verificationService = mock(EmailVerificationService.class);
    private final AuthService service = new AuthService(
            userRepository, customerRepository, passwordEncoder, invitationService, verificationService);

    @Test
    void registrationCanSkipEmailVerificationWhenConfigured() {
        ReflectionTestUtils.setField(service, "emailVerificationRequired", false);
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.register(new RegisterRequest(
                " New User ", " USER@example.com ", "password123", " "));

        assertTrue(response.emailVerified());
        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User created = captor.getValue();
        assertEquals("New User", created.getFullName());
        assertNull(created.getEmailVerificationTokenHash());
        assertNull(created.getEmailVerificationExpiresAt());
        assertNull(created.getEmailVerificationSentAt());
        verifyNoInteractions(verificationService);
    }

    @Test
    void registrationRejectsDuplicateEmailBeforeSaving() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.register(new RegisterRequest("User", "USER@example.com", "password123", null)));

        assertEquals("EMAIL_ALREADY_EXISTS", exception.getCode());
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void registrationValidatesUtf8PasswordLengthBeforeLookup() {
        BusinessException tooShort = assertThrows(
                BusinessException.class,
                () -> service.register(new RegisterRequest("User", "user@example.com", "short", null)));
        BusinessException tooLong = assertThrows(
                BusinessException.class,
                () -> service.register(new RegisterRequest("User", "user@example.com", "é".repeat(37), null)));

        assertEquals("VALIDATION_ERROR", tooShort.getCode());
        assertEquals("VALIDATION_ERROR", tooLong.getCode());
        verifyNoInteractions(userRepository, passwordEncoder, verificationService);
    }

    @Test
    void registrationRethrowsUnrelatedDatabaseConstraintFailures() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(verificationService.createToken()).thenReturn("token");
        when(verificationService.hashToken("token")).thenReturn("hash");
        org.springframework.dao.DataIntegrityViolationException failure =
                new org.springframework.dao.DataIntegrityViolationException("unrelated");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(failure);

        assertEquals(
                failure,
                assertThrows(
                        org.springframework.dao.DataIntegrityViolationException.class,
                        () -> service.register(new RegisterRequest("User", "user@example.com", "password123", null))));
    }

    @Test
    void registrationMapsConcurrentEmailConstraintViolation() {
        when(userRepository.existsByEmailIgnoreCase("user@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(verificationService.createToken()).thenReturn("raw-token");
        when(verificationService.hashToken("raw-token")).thenReturn("hashed-token");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
                "duplicate",
                new SQLException("Duplicate entry for key 'users.email'", "23000", 1062)));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.register(new RegisterRequest("User", "user@example.com", "password123", null)));

        assertEquals("EMAIL_ALREADY_EXISTS", exception.getCode());
        verify(verificationService, never()).sendVerificationEmail(any(), any());
    }

    @Test
    void devLoginNormalizesEmailAndReturnsActiveAccountWithoutCustomerProfile() {
        User user = activeUser();
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(21L)).thenReturn(Optional.empty());

        var response = service.devLogin(" User@Example.com ");

        assertEquals("user@example.com", response.email());
        assertFalse(response.hasCustomerProfile());
        verify(userRepository).findByEmailIgnoreCase("user@example.com");
    }

    @Test
    void devLoginRejectsMissingAndLockedAccounts() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        BusinessException missing = assertThrows(
                BusinessException.class, () -> service.devLogin("missing@example.com"));
        assertEquals("USER_NOT_FOUND", missing.getCode());

        User locked = activeUser();
        locked.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmailIgnoreCase("locked@example.com")).thenReturn(Optional.of(locked));
        BusinessException lockedException = assertThrows(
                BusinessException.class, () -> service.devLogin("locked@example.com"));
        assertEquals("ACCOUNT_LOCKED", lockedException.getCode());
    }

    @Test
    void loginAllowsVerifiedUserWhenEmailVerificationIsDisabledAndRejectsOversizedPassword() {
        ReflectionTestUtils.setField(service, "emailVerificationRequired", false);
        User user = activeUser();
        user.setPasswordHash("encoded");
        when(userRepository.findByEmailIgnoreCase("user@example.com")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("password123", "encoded")).thenReturn(true);

        assertEquals("user@example.com", service.login(
                new com.warehouse.auth.dto.LoginRequest("user@example.com", "password123")).email());
        assertThrows(
                BusinessException.class,
                () -> service.login(
                        new com.warehouse.auth.dto.LoginRequest("user@example.com", "x".repeat(73))));
        verify(passwordEncoder, never()).matches("x".repeat(73), "encoded");
    }

    @Test
    void setupPasswordConsumesValidInvitationToken() {
        User user = activeUser();
        user.setPasswordSetupTokenHash("hashed-token");
        user.setPasswordSetupExpiresAt(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusHours(1));
        when(invitationService.hashToken("raw-token")).thenReturn("hashed-token");
        when(userRepository.findByPasswordSetupTokenHash("hashed-token")).thenReturn(Optional.of(user));
        when(passwordEncoder.encode("new-password1")).thenReturn("new-hash");
        when(userRepository.save(user)).thenReturn(user);
        when(customerRepository.findByUserId(21L)).thenReturn(Optional.empty());

        var response = service.setupPassword(new SetupPasswordRequest("raw-token", "new-password1"));

        assertEquals("new-hash", user.getPasswordHash());
        assertNull(user.getPasswordSetupTokenHash());
        assertNull(user.getPasswordSetupExpiresAt());
        assertEquals(21L, response.id());
        verify(userRepository).save(user);
    }

    @Test
    void setupPasswordRejectsUnknownAndExpiredTokens() {
        when(invitationService.hashToken("unknown")).thenReturn("unknown-hash");
        when(userRepository.findByPasswordSetupTokenHash("unknown-hash")).thenReturn(Optional.empty());
        BusinessException unknown = assertThrows(
                BusinessException.class,
                () -> service.setupPassword(new SetupPasswordRequest("unknown", "password123")));
        assertEquals("INVALID_OR_EXPIRED_SETUP_TOKEN", unknown.getCode());

        User expired = activeUser();
        expired.setPasswordSetupExpiresAt(null);
        when(invitationService.hashToken("expired")).thenReturn("expired-hash");
        when(userRepository.findByPasswordSetupTokenHash("expired-hash")).thenReturn(Optional.of(expired));
        BusinessException noExpiry = assertThrows(
                BusinessException.class,
                () -> service.setupPassword(new SetupPasswordRequest("expired", "password123")));
        assertEquals("INVALID_OR_EXPIRED_SETUP_TOKEN", noExpiry.getCode());
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void currentUserRejectsRemovedOrLockedAccount() {
        when(userRepository.findByEmailIgnoreCase("removed@example.com")).thenReturn(Optional.empty());
        BusinessException removed = assertThrows(
                BusinessException.class, () -> service.getCurrentUser("removed@example.com"));
        assertEquals("UNAUTHENTICATED", removed.getCode());

        User locked = activeUser();
        locked.setStatus(UserStatus.LOCKED);
        when(userRepository.findByEmailIgnoreCase("locked@example.com")).thenReturn(Optional.of(locked));
        BusinessException lockedException = assertThrows(
                BusinessException.class, () -> service.getCurrentUser("locked@example.com"));
        assertEquals("ACCOUNT_LOCKED", lockedException.getCode());
    }

    @Test
    void resendIssuesAndSendsFreshTokenForEligibleAccount() {
        User user = activeUser();
        user.setEmail("user@example.com");
        user.setEmailVerified(false);
        user.setEmailVerificationSentAt(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusMinutes(2));
        when(userRepository.lockByEmailForVerification("user@example.com")).thenReturn(Optional.of(user));
        when(verificationService.createToken()).thenReturn("fresh-token");
        when(verificationService.hashToken("fresh-token")).thenReturn("fresh-hash");
        when(userRepository.saveAndFlush(user)).thenReturn(user);

        service.resendEmailVerification(new ResendEmailVerificationRequest(" USER@example.com "));

        assertEquals("fresh-hash", user.getEmailVerificationTokenHash());
        assertTrue(user.getEmailVerificationExpiresAt().isAfter(LocalDateTime.now()));
        verify(verificationService).sendVerificationEmail(user, "fresh-token");
    }

    @Test
    void resendSkipsDisabledUnknownVerifiedAndLockedAccounts() {
        ReflectionTestUtils.setField(service, "emailVerificationRequired", false);
        service.resendEmailVerification(new ResendEmailVerificationRequest("user@example.com"));
        verifyNoInteractions(userRepository, verificationService);

        ReflectionTestUtils.setField(service, "emailVerificationRequired", true);
        when(userRepository.lockByEmailForVerification("missing@example.com")).thenReturn(Optional.empty());
        User verified = activeUser();
        verified.setEmailVerified(true);
        when(userRepository.lockByEmailForVerification("verified@example.com")).thenReturn(Optional.of(verified));
        User locked = activeUser();
        locked.setEmailVerified(false);
        locked.setStatus(UserStatus.LOCKED);
        when(userRepository.lockByEmailForVerification("locked@example.com")).thenReturn(Optional.of(locked));

        service.resendEmailVerification(new ResendEmailVerificationRequest("missing@example.com"));
        service.resendEmailVerification(new ResendEmailVerificationRequest("verified@example.com"));
        service.resendEmailVerification(new ResendEmailVerificationRequest("locked@example.com"));

        verify(verificationService, never()).createToken();
    }

    @Test
    void emailVerificationRejectsTokenWithoutExpiry() {
        User user = activeUser();
        user.setEmailVerified(false);
        user.setEmailVerificationExpiresAt(null);
        when(verificationService.hashToken("token")).thenReturn("hashed-token");
        when(userRepository.findLockedByEmailVerificationTokenHash("hashed-token"))
                .thenReturn(Optional.of(user));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.verifyEmail(new VerifyEmailRequest("token")));

        assertEquals("INVALID_OR_EXPIRED_VERIFICATION_TOKEN", exception.getCode());
        assertFalse(user.isEmailVerified());
        verify(userRepository, never()).save(user);
    }

    private User activeUser() {
        User user = new User();
        user.setId(21L);
        user.setEmail("user@example.com");
        user.setFullName("Test User");
        user.setRole(UserRole.CUSTOMER);
        user.setStatus(UserStatus.ACTIVE);
        user.setLoginMethod(LoginMethod.EMAIL);
        user.setEmailVerified(true);
        return user;
    }
}
