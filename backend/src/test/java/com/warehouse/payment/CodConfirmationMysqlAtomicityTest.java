package com.warehouse.payment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.payment.service.PaymentService;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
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

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-that-is-long-enough-for-hs256",
        "app.google.oauth-enabled=false"
})
class CodConfirmationMysqlAtomicityTest {
    private static final String SUFFIX = UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private PaymentService paymentService;

    private String customerAEmail;
    private String customerBEmail;
    private String adminEmail;
    private Long customerAId;
    private Long customerBId;
    private Long orderId;
    private Long validInvoiceId;
    private Long secondValidInvoiceId;
    private Long foreignInvoiceId;
    private String failingPaymentTrigger;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", CodConfirmationMysqlAtomicityTest::testDatabaseUrl);
        registry.add("spring.datasource.username", () -> System.getProperty("mysql.integration.username", "root"));
        registry.add("spring.datasource.password", () -> System.getProperty("mysql.integration.password", ""));
    }

    private static String testDatabaseUrl() {
        String url = System.getProperty("mysql.integration.url");
        if (url == null || !url.contains("warehouse_db_test")) {
            throw new IllegalStateException("COD integration test must use warehouse_db_test");
        }
        return url;
    }

    @BeforeEach
    void insertIsolatedFixture() {
        customerAEmail = "be2-cod-a-" + SUFFIX + "@example.test";
        customerBEmail = "be2-cod-b-" + SUFFIX + "@example.test";
        adminEmail = "be2-cod-admin-" + SUFFIX + "@example.test";
        LocalDateTime now = LocalDateTime.now();
        Long customerAUserId = insertUser(customerAEmail, "CUSTOMER", now);
        Long customerBUserId = insertUser(customerBEmail, "CUSTOMER", now);
        Long adminUserId = insertUser(adminEmail, "ADMIN", now);
        customerAId = insertCustomer(customerAUserId, "A", now);
        customerBId = insertCustomer(customerBUserId, "B", now);
        jdbc.update("INSERT INTO outbound_orders "
                        + "(order_code, customer_id, created_by, recipient_name, recipient_phone, delivery_address, "
                        + "status, payment_method, cod_amount, cod_status, created_at) "
                        + "VALUES (?, ?, ?, 'Receiver', '0900000000', 'Test address', 'DELIVERED', 'COD', 500.00, 'COLLECTED', ?)",
                "BE2-COD-" + SUFFIX, customerAId, customerAUserId, now);
        orderId = jdbc.queryForObject("SELECT id FROM outbound_orders WHERE order_code = ?", Long.class, "BE2-COD-" + SUFFIX);
        validInvoiceId = insertInvoice(customerAId, "A", new BigDecimal("100.00"), now);
        secondValidInvoiceId = insertInvoice(customerAId, "C", new BigDecimal("100.00"), now);
        foreignInvoiceId = insertInvoice(customerBId, "B", new BigDecimal("100.00"), now);
        // Keep the administrator id referenced in fixture state so the FK target is explicit and verified.
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE id = ? AND role = 'ADMIN'", Integer.class, adminUserId));
    }

    @AfterEach
    void removeIsolatedFixture() {
        if (failingPaymentTrigger != null) {
            jdbc.execute("DROP TRIGGER IF EXISTS " + failingPaymentTrigger);
        }
        if (validInvoiceId != null || secondValidInvoiceId != null || foreignInvoiceId != null) {
            jdbc.update("DELETE FROM payments WHERE invoice_id IN (?, ?, ?)",
                    validInvoiceId, secondValidInvoiceId, foreignInvoiceId);
            jdbc.update("DELETE FROM invoice_items WHERE invoice_id IN (?, ?, ?)",
                    validInvoiceId, secondValidInvoiceId, foreignInvoiceId);
            jdbc.update("DELETE FROM invoices WHERE id IN (?, ?, ?)",
                    validInvoiceId, secondValidInvoiceId, foreignInvoiceId);
        }
        if (orderId != null) {
            jdbc.update("DELETE FROM outbound_order_items WHERE order_id = ?", orderId);
            jdbc.update("DELETE FROM outbound_orders WHERE id = ?", orderId);
        }
        if (customerAId != null) jdbc.update("DELETE FROM customers WHERE id = ?", customerAId);
        if (customerBId != null) jdbc.update("DELETE FROM customers WHERE id = ?", customerBId);
        if (customerAEmail != null) jdbc.update("DELETE FROM users WHERE email = ?", customerAEmail);
        if (customerBEmail != null) jdbc.update("DELETE FROM users WHERE email = ?", customerBEmail);
        if (adminEmail != null) jdbc.update("DELETE FROM users WHERE email = ?", adminEmail);
    }

    @Test
    void foreignInvoiceInOffsetRequestLeavesCodOrderAndEarlierInvoiceUnchanged() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> paymentService.confirmCodOrder(orderId, List.of(validInvoiceId, foreignInvoiceId), adminEmail));

        assertEquals("RESOURCE_NOT_FOUND", exception.getCode());
        assertEquals(InvoiceStatus.UNPAID.name(), jdbc.queryForObject(
                "SELECT status FROM invoices WHERE id = ?", String.class, validInvoiceId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE invoice_id = ?", Integer.class, validInvoiceId));
        assertEquals("COLLECTED", jdbc.queryForObject(
                "SELECT cod_status FROM outbound_orders WHERE id = ?", String.class, orderId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE invoice_id = ?", Integer.class, foreignInvoiceId));
    }

    @Test
    void paymentInsertFailureOnLaterOffsetRollsBackEarlierInvoiceAndPayment() {
        failingPaymentTrigger = "be2_cod_fail_" + SUFFIX;
        jdbc.execute("CREATE TRIGGER " + failingPaymentTrigger + " BEFORE INSERT ON payments FOR EACH ROW "
                + "BEGIN IF NEW.invoice_id = " + secondValidInvoiceId + " THEN "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'BE2 forced COD rollback'; END IF; END");

        assertThrows(RuntimeException.class, () -> paymentService.confirmCodOrder(
                orderId, List.of(validInvoiceId, secondValidInvoiceId), adminEmail));

        assertEquals(InvoiceStatus.UNPAID.name(), jdbc.queryForObject(
                "SELECT status FROM invoices WHERE id = ?", String.class, validInvoiceId));
        assertEquals(InvoiceStatus.UNPAID.name(), jdbc.queryForObject(
                "SELECT status FROM invoices WHERE id = ?", String.class, secondValidInvoiceId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM payments WHERE invoice_id IN (?, ?)", Integer.class,
                validInvoiceId, secondValidInvoiceId));
        assertEquals("COLLECTED", jdbc.queryForObject(
                "SELECT cod_status FROM outbound_orders WHERE id = ?", String.class, orderId));
    }

    private Long insertUser(String email, String role, LocalDateTime createdAt) {
        jdbc.update("INSERT INTO users (full_name, email, role, status, created_at) VALUES (?, ?, ?, 'ACTIVE', ?)",
                "BE2 COD test", email, role, createdAt);
        return jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
    }

    private Long insertCustomer(Long userId, String label, LocalDateTime createdAt) {
        String code = "BE2COD" + label + SUFFIX;
        jdbc.update("INSERT INTO customers (user_id, customer_code, business_name, phone, address, service_package, capacity_m3, created_at) "
                        + "VALUES (?, ?, ?, '0900000000', 'Test address', 'STANDARD', 100.00, ?)",
                userId, code, "BE2 COD " + label + " " + SUFFIX, createdAt);
        return jdbc.queryForObject("SELECT id FROM customers WHERE customer_code = ?", Long.class, code);
    }

    private Long insertInvoice(Long ownerId, String label, BigDecimal amount, LocalDateTime createdAt) {
        String code = "BE2CODINV" + label + SUFFIX;
        jdbc.update("INSERT INTO invoices "
                        + "(invoice_code, customer_id, description, amount, vat_rate, vat_amount, total_amount, status, created_at) "
                        + "VALUES (?, ?, 'COD rollback fixture', ?, 0.00, 0.00, ?, 'UNPAID', ?)",
                code, ownerId, amount, amount, createdAt);
        return jdbc.queryForObject("SELECT id FROM invoices WHERE invoice_code = ?", Long.class, code);
    }
}
