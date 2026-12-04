package com.warehouse.email;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.warehouse.outbound.service.OutboundOrderService;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-that-is-long-enough-for-hs256",
        "spring.mail.username=warehouse@example.test",
        "app.google.oauth-enabled=false"
})
class OutboundEmailAfterCommitMysqlTest {
    private static final String SUFFIX = UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private OutboundOrderService outboundOrderService;
    @Autowired private PlatformTransactionManager transactionManager;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    private org.springframework.mail.javamail.JavaMailSender mailSender;

    private String email;
    private String customerCode;
    private String orderCode;
    private Long userId;
    private Long customerId;
    private Long orderId;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", OutboundEmailAfterCommitMysqlTest::testDatabaseUrl);
        registry.add("spring.datasource.username", () -> System.getProperty("mysql.integration.username", "root"));
        registry.add("spring.datasource.password", () -> System.getProperty("mysql.integration.password", ""));
    }

    private static String testDatabaseUrl() {
        String url = System.getProperty("mysql.integration.url");
        if (url == null || !url.contains("warehouse_db_test")) {
            throw new IllegalStateException("Email transaction test must use warehouse_db_test");
        }
        return url;
    }

    @BeforeEach
    void insertIsolatedFixture() {
        email = "be2-mail-" + SUFFIX + "@example.test";
        customerCode = "BE2MAIL" + SUFFIX;
        orderCode = "BE2-MAIL-" + SUFFIX;
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("INSERT INTO users (full_name, email, role, status, created_at) VALUES (?, ?, 'CUSTOMER', 'ACTIVE', ?)",
                "BE2 mail test", email, now);
        userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO customers (user_id, customer_code, business_name, phone, address, billing_email, service_package, capacity_m3, created_at) "
                        + "VALUES (?, ?, ?, '0900000000', 'Test address', ?, 'STANDARD', 100.00, ?)",
                userId, customerCode, "BE2 Mail " + SUFFIX, email, now);
        customerId = jdbc.queryForObject("SELECT id FROM customers WHERE customer_code = ?", Long.class, customerCode);
        jdbc.update("INSERT INTO outbound_orders "
                        + "(order_code, customer_id, created_by, recipient_name, recipient_phone, delivery_address, "
                        + "status, payment_method, cod_amount, cod_status, created_at) "
                        + "VALUES (?, ?, ?, 'Receiver', '0900000000', 'Test address', 'PACKED', 'VNPAY', 0, 'NONE', ?)",
                orderCode, customerId, userId, now);
        orderId = jdbc.queryForObject("SELECT id FROM outbound_orders WHERE order_code = ?", Long.class, orderCode);
    }

    @AfterEach
    void removeIsolatedFixture() {
        if (orderId != null) {
            jdbc.update("DELETE FROM email_notifications WHERE outbound_order_id = ?", orderId);
            jdbc.update("DELETE FROM outbound_order_items WHERE order_id = ?", orderId);
            jdbc.update("DELETE FROM outbound_orders WHERE id = ?", orderId);
        }
        if (customerId != null) jdbc.update("DELETE FROM customers WHERE id = ?", customerId);
        if (email != null) jdbc.update("DELETE FROM users WHERE email = ?", email);
    }

    @Test
    void rolledBackHandoverDoesNotSendOrRecordNotification() {
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            outboundOrderService.markInDelivery(orderId, email);
            status.setRollbackOnly();
        });

        assertEquals("PACKED", jdbc.queryForObject(
                "SELECT status FROM outbound_orders WHERE id = ?", String.class, orderId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM email_notifications WHERE outbound_order_id = ?", Integer.class, orderId));
    }

    @Test
    void successfulDeliverySendsOneEmailAfterCommitAndRejectsRepeatedConfirmation() {
        jdbc.update("UPDATE outbound_orders SET status='IN_DELIVERY' WHERE id=?", orderId);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(status -> {
            outboundOrderService.markDelivered(orderId);
            org.mockito.Mockito.verifyNoInteractions(mailSender);
        });
        assertEquals("DELIVERED", jdbc.queryForObject("SELECT status FROM outbound_orders WHERE id=?",String.class,orderId));
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM email_notifications WHERE outbound_order_id=? AND status='SENT'",Integer.class,orderId));
        var mail = org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);
        org.mockito.Mockito.verify(mailSender).send(mail.capture());
        assertEquals(email, mail.getValue().getTo()[0]);
        org.junit.jupiter.api.Assertions.assertTrue(mail.getValue().getSubject().contains("đã giao hàng thành công"));
        org.junit.jupiter.api.Assertions.assertThrows(com.warehouse.common.exception.BusinessException.class,
                () -> outboundOrderService.markDelivered(orderId));
        org.mockito.Mockito.verifyNoMoreInteractions(mailSender);
    }

    @Test
    void rolledBackDeliveryDoesNotSendEmail() {
        jdbc.update("UPDATE outbound_orders SET status='IN_DELIVERY' WHERE id=?", orderId);
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            outboundOrderService.markDelivered(orderId);
            status.setRollbackOnly();
        });
        assertEquals("IN_DELIVERY",jdbc.queryForObject("SELECT status FROM outbound_orders WHERE id=?",String.class,orderId));
        assertEquals(0,jdbc.queryForObject("SELECT COUNT(*) FROM email_notifications WHERE outbound_order_id=?",Integer.class,orderId));
        org.mockito.Mockito.verifyNoInteractions(mailSender);
    }

    @Test
    void smtpFailureIsRecordedWithoutRevertingSuccessfulDelivery() {
        jdbc.update("UPDATE outbound_orders SET status='IN_DELIVERY' WHERE id=?", orderId);
        org.mockito.Mockito.doThrow(new org.springframework.mail.MailSendException("SMTP unavailable"))
                .when(mailSender).send(org.mockito.ArgumentMatchers.any(org.springframework.mail.SimpleMailMessage.class));
        outboundOrderService.markDelivered(orderId);
        assertEquals("DELIVERED",jdbc.queryForObject("SELECT status FROM outbound_orders WHERE id=?",String.class,orderId));
        assertEquals(1,jdbc.queryForObject("SELECT COUNT(*) FROM email_notifications WHERE outbound_order_id=? AND status='FAILED'",Integer.class,orderId));
    }
}
