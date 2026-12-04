package com.warehouse.email.config;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import tools.jackson.databind.ObjectMapper;

/** Reuses all existing email workflows and history; only the transport changes. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "app.mail.provider", havingValue = "brevo")
public class BrevoMailConfiguration {
    @Bean
    public JavaMailSender brevoMailSender(ObjectMapper mapper,
            @Value("${app.mail.brevo.api-key}") String apiKey) {
        if (apiKey.isBlank()) throw new IllegalStateException("BREVO_API_KEY is required");
        return new BrevoMailSender(mapper, apiKey, HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10)).build());
    }

    static class BrevoMailSender extends JavaMailSenderImpl {
        private final ObjectMapper mapper;
        private final String apiKey;
        private final HttpClient client;
        BrevoMailSender(ObjectMapper mapper, String apiKey, HttpClient client) {
            this.mapper = mapper; this.apiKey = apiKey; this.client = client;
        }
        @Override public void send(SimpleMailMessage message) { send(new SimpleMailMessage[]{message}); }
        @Override public void send(SimpleMailMessage... messages) {
            for (SimpleMailMessage message : messages) {
                if (message.getFrom() == null || message.getTo() == null || message.getTo().length == 0)
                    throw new MailSendException("Email sender and recipients are required");
                Map<String,Object> body = new LinkedHashMap<>();
                body.put("sender", Map.of("email", message.getFrom(), "name", "Kho SGU"));
                body.put("to", Arrays.stream(message.getTo()).map(email -> Map.of("email", email)).toList());
                body.put("subject", message.getSubject() == null ? "Kho SGU" : message.getSubject());
                body.put("textContent", message.getText() == null ? "" : message.getText());
                if (message.getReplyTo() != null) body.put("replyTo", Map.of("email", message.getReplyTo()));
                try {
                    var request = HttpRequest.newBuilder(URI.create("https://api.brevo.com/v3/smtp/email"))
                            .timeout(Duration.ofSeconds(20)).header("api-key", apiKey)
                            .header("Content-Type", "application/json")
                            .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body))).build();
                    var response = client.send(request, HttpResponse.BodyHandlers.discarding());
                    if (response.statusCode() != 201)
                        throw new MailSendException("Email provider rejected request (HTTP " + response.statusCode() + ")");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new MailSendException("Email request interrupted", e);
                } catch (java.io.IOException e) {
                    throw new MailSendException("Cannot connect to email provider", e);
                }
            }
        }
    }
}
