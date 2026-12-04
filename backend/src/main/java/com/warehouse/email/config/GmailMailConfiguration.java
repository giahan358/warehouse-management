package com.warehouse.email.config;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMailMessage;
import tools.jackson.databind.ObjectMapper;

/** Cloud transport only. Without app.mail.provider=gmail, Spring keeps local SMTP. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "gmail")
public class GmailMailConfiguration {
    @Bean
    public JavaMailSender gmailMailSender(ObjectMapper mapper,
            @Value("${app.mail.gmail.client-id}") String clientId,
            @Value("${app.mail.gmail.client-secret}") String clientSecret,
            @Value("${app.mail.gmail.refresh-token}") String refreshToken,
            @Value("${spring.mail.username}") String from) {
        return new GmailMailSender(mapper, clientId, clientSecret, refreshToken, from,
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build(), Clock.systemUTC());
    }

    static class GmailMailSender extends JavaMailSenderImpl {
        private final ObjectMapper mapper;
        private final String clientId, clientSecret, refreshToken, from;
        private final HttpClient client;
        private final Clock clock;
        private String accessToken;
        private Instant tokenExpiry = Instant.EPOCH;

        GmailMailSender(ObjectMapper mapper, String clientId, String clientSecret, String refreshToken,
                String from, HttpClient client, Clock clock) {
            if (clientId == null || clientId.isBlank() || clientSecret == null || clientSecret.isBlank()
                    || refreshToken == null || refreshToken.isBlank() || from == null || from.isBlank())
                throw new IllegalStateException("GMAIL_CLIENT_ID, GMAIL_CLIENT_SECRET, GMAIL_REFRESH_TOKEN and MAIL_FROM are required");
            try { new InternetAddress(from, true).validate(); }
            catch (jakarta.mail.internet.AddressException e) {
                throw new IllegalStateException("MAIL_FROM must be the authorized Gmail address");
            }
            this.mapper = mapper; this.clientId = clientId; this.clientSecret = clientSecret;
            this.refreshToken = refreshToken; this.from = from; this.client = client; this.clock = clock;
            setDefaultEncoding(StandardCharsets.UTF_8.name());
        }

        @Override public void send(SimpleMailMessage message) { send(new SimpleMailMessage[]{message}); }
        @Override public void send(SimpleMailMessage... messages) {
            for (SimpleMailMessage source : messages) {
                MimeMessage mime = createMimeMessage();
                source.copyTo(new MimeMailMessage(mime));
                send(mime);
            }
        }

        @Override public void send(MimeMessage message) { send(new MimeMessage[]{message}); }
        @Override public void send(MimeMessage... messages) {
            for (MimeMessage message : messages) {
                try {
                    // Send only as the mailbox authorized by the refresh token, never as a customer.
                    message.setFrom(new InternetAddress(from, "Kho SGU", StandardCharsets.UTF_8.name()));
                    if (message.getAllRecipients() == null || message.getAllRecipients().length == 0)
                        throw new MailSendException("Email recipients are required");
                    message.saveChanges();
                    var bytes = new ByteArrayOutputStream();
                    message.writeTo(bytes);
                    String body = mapper.writeValueAsString(Map.of("raw",
                            Base64.getUrlEncoder().withoutPadding().encodeToString(bytes.toByteArray())));
                    String token = token();
                    int status = deliver(body, token);
                    // Only retry explicit authentication rejection. Never retry an ambiguous send timeout.
                    if (status == 401) {
                        invalidate(token);
                        status = deliver(body, token());
                    }
                    if (status != 200)
                        throw new MailSendException("Gmail rejected email (HTTP " + status + ")");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new MailSendException("Gmail request interrupted");
                } catch (IOException | jakarta.mail.MessagingException e) {
                    // Do not put credentials, provider response bodies or message contents in logs/history.
                    throw new MailSendException("Cannot prepare or send email through Gmail API");
                }
            }
        }

        private int deliver(String body, String token) throws IOException, InterruptedException {
            var request = HttpRequest.newBuilder(URI.create("https://gmail.googleapis.com/gmail/v1/users/me/messages/send"))
                    .timeout(Duration.ofSeconds(20)).header("Authorization", "Bearer " + token)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8)).build();
            return client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
        }

        private synchronized void invalidate(String rejectedToken) {
            if (rejectedToken.equals(accessToken)) { accessToken = null; tokenExpiry = Instant.EPOCH; }
        }

        private synchronized String token() throws IOException, InterruptedException {
            if (accessToken != null && clock.instant().isBefore(tokenExpiry)) return accessToken;
            String form = "grant_type=refresh_token&client_id=" + encode(clientId)
                    + "&client_secret=" + encode(clientSecret) + "&refresh_token=" + encode(refreshToken);
            var request = HttpRequest.newBuilder(URI.create("https://oauth2.googleapis.com/token"))
                    .timeout(Duration.ofSeconds(20)).header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form)).build();
            var response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200)
                throw new MailSendException("Cannot renew Gmail authorization (HTTP " + response.statusCode()
                        + "). Check Gmail credentials and reauthorize if the refresh token expired or was revoked.");
            try {
                var json = mapper.readTree(response.body());
                String value = json.path("access_token").asText("");
                long lifetime = json.path("expires_in").asLong(0);
                if (value.isBlank() || lifetime <= 0) throw new IllegalArgumentException();
                accessToken = value;
                tokenExpiry = clock.instant().plusSeconds(Math.max(0, lifetime - 60));
                return value;
            } catch (RuntimeException e) {
                throw new MailSendException("Invalid Gmail token response");
            }
        }

        private static String encode(String value) { return URLEncoder.encode(value, StandardCharsets.UTF_8); }
    }
}
