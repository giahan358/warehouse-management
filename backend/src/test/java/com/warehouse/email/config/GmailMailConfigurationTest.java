package com.warehouse.email.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import tools.jackson.databind.json.JsonMapper;

class GmailMailConfigurationTest {
    private final HttpClient client = mock(HttpClient.class);
    private final Clock clock = mock(Clock.class);
    private final JsonMapper mapper = JsonMapper.builder().build();
    private GmailMailConfiguration.GmailMailSender sender;

    @BeforeEach void setup() {
        when(clock.instant()).thenReturn(Instant.parse("2026-12-04T00:00:00Z"));
        sender = new GmailMailConfiguration.GmailMailSender(mapper, "mail-client", "secret+&",
                "refresh+&", "sender@example.test", client, clock);
    }

    @Test void sendsUtf8MimeAndReusesAccessTokenUntilExpiry() throws Exception {
        doReturn(response(200, "{\"access_token\":\"access-one\",\"expires_in\":3600}"),
                response(200, ""), response(200, ""),
                response(200, "{\"access_token\":\"access-two\",\"expires_in\":3600}"), response(200, ""))
                .when(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        sender.send(mail());
        sender.send(mail());
        when(clock.instant()).thenReturn(Instant.parse("2026-12-04T01:00:00Z"));
        sender.send(mail());
        var requests = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client, times(5)).send(requests.capture(), any(HttpResponse.BodyHandler.class));
        var all = requests.getAllValues();
        assertEquals("https://oauth2.googleapis.com/token", all.get(0).uri().toString());
        assertTrue(body(all.get(0)).contains("client_secret=secret%2B%26"));
        assertTrue(body(all.get(0)).contains("refresh_token=refresh%2B%26"));
        assertEquals("https://gmail.googleapis.com/gmail/v1/users/me/messages/send", all.get(1).uri().toString());
        assertEquals("Bearer access-one", all.get(2).headers().firstValue("Authorization").orElseThrow());
        assertEquals("Bearer access-two", all.get(4).headers().firstValue("Authorization").orElseThrow());
        byte[] raw = Base64.getUrlDecoder().decode(mapper.readTree(body(all.get(1))).get("raw").asText());
        var mime = new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(raw));
        assertEquals("Hóa đơn Kho SGU", mime.getSubject());
        assertEquals("Đã giao hàng thành công", ((String) mime.getContent()).strip());
        assertEquals("customer@example.test", mime.getAllRecipients()[0].toString());
        assertEquals("reply@example.test", mime.getReplyTo()[0].toString());
        assertTrue(mime.getFrom()[0].toString().contains("sender@example.test"));
    }

    @Test void refreshesOnceAfter401AndDoesNotLoop() throws Exception {
        doReturn(response(200, "{\"access_token\":\"old\",\"expires_in\":3600}"), response(401, ""),
                response(200, "{\"access_token\":\"new\",\"expires_in\":3600}"), response(401, ""))
                .when(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        assertTrue(assertThrows(MailSendException.class, () -> sender.send(mail())).getMessage().contains("401"));
        verify(client, times(4)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test void expiredRefreshTokenFailsWithoutLeakingProviderBody() throws Exception {
        doReturn(response(400, "{\"error\":\"invalid_grant\",\"private\":\"DO-NOT-LOG\"}"))
                .when(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        var error = assertThrows(MailSendException.class, () -> sender.send(mail()));
        assertTrue(error.getMessage().contains("reauthorize"));
        assertFalse(error.getMessage().contains("DO-NOT-LOG"));
        verify(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test void rateLimitIsNotRetriedToAvoidDuplicateNotifications() throws Exception {
        doReturn(response(200, "{\"access_token\":\"access\",\"expires_in\":3600}"), response(429, ""))
                .when(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        assertTrue(assertThrows(MailSendException.class, () -> sender.send(mail())).getMessage().contains("429"));
        verify(client, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test void malformedTokenResponseIsSanitized() throws Exception {
        doReturn(response(200, "private-invalid-json"))
                .when(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        var error = assertThrows(MailSendException.class, () -> sender.send(mail()));
        assertEquals("Invalid Gmail token response", error.getMessage());
    }

    @Test void missingRecipientsDoNotContactGoogle() {
        var mail = mail(); mail.setTo(new String[0]);
        assertThrows(MailSendException.class, () -> sender.send(mail));
        verifyNoInteractions(client);
    }

    @Test void transportFailureIsNotRetriedOrLeaked() throws Exception {
        doReturn(response(200, "{\"access_token\":\"access\",\"expires_in\":3600}"))
                .doThrow(new java.io.IOException("private-provider-details"))
                .when(client).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
        var error = assertThrows(MailSendException.class, () -> sender.send(mail()));
        assertFalse(error.getMessage().contains("private-provider-details"));
        verify(client, times(2)).send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class));
    }

    @Test void refusesMissingCredentials() {
        assertThrows(IllegalStateException.class, () -> new GmailMailConfiguration.GmailMailSender(
                mapper, "id", "", "refresh", "sender@example.test", client, clock));
    }

    private SimpleMailMessage mail() {
        var mail = new SimpleMailMessage();
        mail.setFrom("sender@example.test"); mail.setTo("customer@example.test");
        mail.setReplyTo("reply@example.test");
        mail.setSubject("Hóa đơn Kho SGU"); mail.setText("Đã giao hàng thành công");
        return mail;
    }

    @SuppressWarnings("unchecked")
    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status); when(response.body()).thenReturn(body);
        return response;
    }

    private String body(HttpRequest request) throws Exception {
        var bytes = new ByteArrayOutputStream(); var done = new CompletableFuture<Void>();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription subscription) { subscription.request(Long.MAX_VALUE); }
            public void onNext(ByteBuffer buffer) { byte[] chunk = new byte[buffer.remaining()]; buffer.get(chunk); bytes.writeBytes(chunk); }
            public void onError(Throwable error) { done.completeExceptionally(error); }
            public void onComplete() { done.complete(null); }
        });
        done.get(2, TimeUnit.SECONDS);
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
