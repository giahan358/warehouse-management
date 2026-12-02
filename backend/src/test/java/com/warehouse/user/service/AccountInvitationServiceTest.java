package com.warehouse.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.user.model.User;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

@ExtendWith(MockitoExtension.class)
class AccountInvitationServiceTest {
    @Mock
    private JavaMailSender mailSender;

    private User invitedUser;

    @BeforeEach
    void setUp() {
        invitedUser = new User();
        invitedUser.setFullName("Warehouse Staff");
        invitedUser.setEmail("staff@example.test");
    }

    @Test
    void setupTokensAreUrlSafeAndHashDeterministically() throws Exception {
        AccountInvitationService service = new AccountInvitationService(mailSender, "sender@example.test", "https://app.test/");
        String first = service.createSetupToken();
        String second = service.createSetupToken();

        assertEquals(43, first.length());
        assertTrueUrlSafe(first);
        assertNotEquals(first, second);
        assertEquals(
                HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                        .digest(first.getBytes(StandardCharsets.UTF_8))),
                service.hashToken(first));
    }

    @Test
    void sendSetupEmailUsesConfiguredSenderAndNormalizedFrontendUrl() {
        AccountInvitationService service =
                new AccountInvitationService(mailSender, "sender@example.test", "https://app.test///");

        service.sendSetupEmail(invitedUser, "url-safe-token");

        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(message.capture());
        assertEquals("sender@example.test", message.getValue().getFrom());
        assertEquals("staff@example.test", message.getValue().getTo()[0]);
        assertEquals("Thiết lập tài khoản Warehouse Management", message.getValue().getSubject());
        org.junit.jupiter.api.Assertions.assertTrue(
                message.getValue().getText().contains("https://app.test/set-password?token=url-safe-token"));
    }

    @Test
    void sendSetupEmailRejectsMissingMailConfiguration() {
        AccountInvitationService service = new AccountInvitationService(mailSender, " ", "https://app.test");

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.sendSetupEmail(invitedUser, "token"));

        assertEquals("EMAIL_NOT_CONFIGURED", exception.getCode());
    }

    @Test
    void sendSetupEmailMapsMailProviderFailureToBusinessError() {
        AccountInvitationService service =
                new AccountInvitationService(mailSender, "sender@example.test", "https://app.test");
        doThrow(new MailSendException("mail unavailable"))
                .when(mailSender)
                .send(any(SimpleMailMessage.class));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.sendSetupEmail(invitedUser, "token"));

        assertEquals("ACCOUNT_INVITATION_EMAIL_FAILED", exception.getCode());
    }

    private void assertTrueUrlSafe(String token) {
        org.junit.jupiter.api.Assertions.assertTrue(token.matches("[A-Za-z0-9_-]{43}"));
    }
}
