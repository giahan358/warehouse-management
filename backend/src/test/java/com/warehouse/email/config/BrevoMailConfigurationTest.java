package com.warehouse.email.config;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import tools.jackson.databind.json.JsonMapper;

class BrevoMailConfigurationTest {
    @Test
    @SuppressWarnings({"unchecked", "rawtypes"})
    void sendsExistingSimpleMailViaHttpsWithoutSmtpAndRetainsVietnamese() throws Exception {
        HttpClient client=mock(HttpClient.class);
        HttpResponse response=mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(201);
        doReturn(response).when(client).send(any(HttpRequest.class),any(HttpResponse.BodyHandler.class));
        var sender=new BrevoMailConfiguration.BrevoMailSender(JsonMapper.builder().build(),"test-key",client);
        SimpleMailMessage mail=new SimpleMailMessage();
        mail.setFrom("sender@example.test");mail.setTo("customer@example.test");
        mail.setSubject("Hóa đơn kho SGU");mail.setText("Đã giao hàng thành công");
        sender.send(mail);
        var request=ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(request.capture(),any(HttpResponse.BodyHandler.class));
        assertEquals("https://api.brevo.com/v3/smtp/email",request.getValue().uri().toString());
        assertEquals("test-key",request.getValue().headers().firstValue("api-key").orElseThrow());
        var body=new java.io.ByteArrayOutputStream();var done=new CompletableFuture<Void>();
        request.getValue().bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription subscription){subscription.request(Long.MAX_VALUE);}
            public void onNext(ByteBuffer buffer){byte[] bytes=new byte[buffer.remaining()];buffer.get(bytes);body.writeBytes(bytes);}
            public void onError(Throwable t){done.completeExceptionally(t);}
            public void onComplete(){done.complete(null);}
        });
        done.get(2,java.util.concurrent.TimeUnit.SECONDS);
        var json=JsonMapper.builder().build().readTree(body.toString(StandardCharsets.UTF_8));
        assertEquals("Đã giao hàng thành công",json.get("textContent").asText());
        assertEquals("customer@example.test",json.get("to").get(0).get("email").asText());
        when(response.statusCode()).thenReturn(429);
        assertThrows(MailSendException.class,()->sender.send(mail));
    }
}
