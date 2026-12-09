package com.warehouse.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.auth.dto.ChangePasswordRequest;
import com.warehouse.auth.dto.LoginRequest;
import com.warehouse.auth.dto.RegisterRequest;
import com.warehouse.auth.dto.VerifyEmailRequest;
import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.user.service.AccountInvitationService;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class AuthServiceEmailVerificationTest {
    private static final String EMAIL = "new.user@example.com";
    private static final String TOKEN = "A".repeat(43);

    @Test
    void registrationStoresOnlyTokenHashAndSendsVerificationLink() {
        UserRepository userRepository = mock(UserRepository.class);
        EmailVerificationService verificationService = mock(EmailVerificationService.class);
        when(verificationService.createToken()).thenReturn(TOKEN);
        when(verificationService.hashToken(TOKEN)).thenReturn("hashed-token");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
        AuthService authService = authService(userRepository, verificationService, passwordEncoder);

        var response = authService.register(new RegisterRequest("New User", EMAIL, "password123", null));

        assertFalse(response.emailVerified());
        var userCaptor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(userCaptor.capture());
        assertFalse(userCaptor.getValue().isEmailVerified());
        assertTrue(passwordEncoder.matches("password123", userCaptor.getValue().getPasswordHash()));
        assertFalse("password123".equals(userCaptor.getValue().getPasswordHash()));
        assertEquals("hashed-token", userCaptor.getValue().getEmailVerificationTokenHash());
        verify(verificationService).sendVerificationEmail(userCaptor.getValue(), TOKEN);
    }

    @Test
    void loginRejectsCorrectPasswordUntilEmailIsVerified() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setEmail(EMAIL);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(false);
        user.setPasswordHash("encoded-password");
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.matches("password123", "encoded-password")).thenReturn(true);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.login(new LoginRequest(EMAIL, "password123")));

        assertEquals("EMAIL_NOT_VERIFIED", exception.getCode());
    }

    @Test
    void loginRejectsIncorrectPasswordForActiveVerifiedAccount() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setEmail(EMAIL);
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setPasswordHash("encoded-password");
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.matches("wrong-password", "encoded-password")).thenReturn(false);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.login(new LoginRequest(EMAIL, "wrong-password")));

        assertEquals("INVALID_CREDENTIALS", exception.getCode());
    }

    @Test
    void verifiedCustomerCanLoginWithoutCustomerProfile() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setId(11L);
        user.setEmail(EMAIL);
        user.setFullName("New Customer");
        user.setRole(UserRole.CUSTOMER);
        user.setStatus(UserStatus.ACTIVE);
        user.setLoginMethod(LoginMethod.EMAIL);
        user.setEmailVerified(true);
        user.setPasswordHash("encoded-password");
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.matches("password123", "encoded-password")).thenReturn(true);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        var response = authService.login(new LoginRequest(EMAIL, "password123"));

        assertTrue(response.emailVerified());
        assertFalse(response.hasCustomerProfile());
        verify(passwordEncoder).matches("password123", "encoded-password");
    }

    @Test
    void googleOnlyAccountUsesGenericInvalidCredentialsForPasswordLogin() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setPasswordHash(null);
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.login(new LoginRequest(EMAIL, "password123")));

        assertEquals("INVALID_CREDENTIALS", exception.getCode());
        org.mockito.Mockito.verifyNoInteractions(passwordEncoder);
    }

    @Test
    void lockedAccountCannotLoginEvenWithCorrectPassword() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setStatus(UserStatus.LOCKED);
        user.setPasswordHash("encoded-password");
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.login(new LoginRequest(EMAIL, "password123")));

        assertEquals("ACCOUNT_LOCKED", exception.getCode());
        org.mockito.Mockito.verifyNoInteractions(passwordEncoder);
    }

    @Test
    void changePasswordRequiresCurrentPasswordAndStoresEncodedNewPassword() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setId(12L);
        user.setEmail(EMAIL);
        user.setStatus(UserStatus.ACTIVE);
        user.setRole(UserRole.CUSTOMER);
        user.setLoginMethod(LoginMethod.EMAIL);
        user.setPasswordHash("old-hash");
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.matches("old-password", "old-hash")).thenReturn(true);
        when(passwordEncoder.encode("new-password1")).thenReturn("new-hash");
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        authService.changePassword(
                EMAIL, new ChangePasswordRequest("old-password", "new-password1"));

        assertEquals("new-hash", user.getPasswordHash());
        verify(userRepository).save(user);
        verify(passwordEncoder).matches("old-password", "old-hash");
        verify(passwordEncoder).encode("new-password1");
    }

    @Test
    void changePasswordRejectsIncorrectCurrentPasswordWithoutSaving() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setEmail(EMAIL);
        user.setStatus(UserStatus.ACTIVE);
        user.setPasswordHash("old-hash");
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(passwordEncoder.matches("wrong-password", "old-hash")).thenReturn(false);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.changePassword(
                        EMAIL, new ChangePasswordRequest("wrong-password", "new-password1")));

        assertEquals("INVALID_CREDENTIALS", exception.getCode());
        org.mockito.Mockito.verify(userRepository, org.mockito.Mockito.never()).save(any(User.class));
    }

    @Test
    void changedPasswordMatchesNewCredentialAndRejectsOldCredential() {
        UserRepository userRepository = mock(UserRepository.class);
        User user = new User();
        user.setId(13L);
        user.setEmail(EMAIL);
        user.setStatus(UserStatus.ACTIVE);
        PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
        user.setPasswordHash(passwordEncoder.encode("old-password"));
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        AuthService authService = authService(
                userRepository, mock(EmailVerificationService.class), passwordEncoder);

        authService.changePassword(
                EMAIL, new ChangePasswordRequest("old-password", "new-password1"));

        assertTrue(passwordEncoder.matches("new-password1", user.getPasswordHash()));
        assertFalse(passwordEncoder.matches("old-password", user.getPasswordHash()));
    }

    @Test
    void verificationConsumesTokenAndMarksAccountVerified() {
        UserRepository userRepository = mock(UserRepository.class);
        EmailVerificationService verificationService = mock(EmailVerificationService.class);
        User user = new User();
        user.setEmailVerified(false);
        user.setEmailVerificationExpiresAt(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusHours(1));
        when(verificationService.hashToken(TOKEN)).thenReturn("hashed-token");
        when(userRepository.findLockedByEmailVerificationTokenHash("hashed-token"))
                .thenReturn(Optional.of(user));
        AuthService authService = authService(
                userRepository, verificationService, mock(PasswordEncoder.class));

        authService.verifyEmail(new VerifyEmailRequest(TOKEN));

        assertTrue(user.isEmailVerified());
        assertNull(user.getEmailVerificationTokenHash());
        assertNull(user.getEmailVerificationExpiresAt());
        verify(userRepository).save(user);
    }

    @Test
    void expiredVerificationTokenIsRejectedWithoutChangingAccount() {
        UserRepository userRepository = mock(UserRepository.class);
        EmailVerificationService verificationService = mock(EmailVerificationService.class);
        User user = new User();
        user.setEmailVerified(false);
        user.setEmailVerificationExpiresAt(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")).minusSeconds(1));
        when(verificationService.hashToken(TOKEN)).thenReturn("hashed-token");
        when(userRepository.findLockedByEmailVerificationTokenHash("hashed-token"))
                .thenReturn(Optional.of(user));
        AuthService authService = authService(
                userRepository, verificationService, mock(PasswordEncoder.class));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.verifyEmail(new VerifyEmailRequest(TOKEN)));

        assertEquals("INVALID_OR_EXPIRED_VERIFICATION_TOKEN", exception.getCode());
        assertFalse(user.isEmailVerified());
    }

    @Test
    void unknownVerificationTokenIsRejected() {
        UserRepository userRepository = mock(UserRepository.class);
        EmailVerificationService verificationService = mock(EmailVerificationService.class);
        when(verificationService.hashToken(TOKEN)).thenReturn("hashed-token");
        when(userRepository.findLockedByEmailVerificationTokenHash("hashed-token"))
                .thenReturn(Optional.empty());
        AuthService authService = authService(
                userRepository, verificationService, mock(PasswordEncoder.class));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> authService.verifyEmail(new VerifyEmailRequest(TOKEN)));

        assertEquals("INVALID_OR_EXPIRED_VERIFICATION_TOKEN", exception.getCode());
    }

    @Test
    void resendUsesAccountLockAndHonorsCooldown() {
        UserRepository userRepository = mock(UserRepository.class);
        EmailVerificationService verificationService = mock(EmailVerificationService.class);
        User user = new User();
        user.setEmail(EMAIL);
        user.setEmailVerified(false);
        user.setEmailVerificationSentAt(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")));
        when(userRepository.lockByEmailForVerification(EMAIL)).thenReturn(Optional.of(user));
        AuthService authService = authService(
                userRepository, verificationService, mock(PasswordEncoder.class));

        authService.resendEmailVerification(new com.warehouse.auth.dto.ResendEmailVerificationRequest(EMAIL));

        verify(userRepository).lockByEmailForVerification(EMAIL);
        org.mockito.Mockito.verifyNoInteractions(verificationService);
    }

    private AuthService authService(
            UserRepository userRepository,
            EmailVerificationService verificationService,
            PasswordEncoder passwordEncoder) {
        return new AuthService(
                userRepository,
                mock(CustomerRepository.class),
                passwordEncoder,
                mock(AccountInvitationService.class),
                verificationService);
    }
}
