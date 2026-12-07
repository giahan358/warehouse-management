package com.warehouse.outbound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.dashboard.repository.DashboardRepository;
import com.warehouse.dashboard.dto.CustomerDashboardResponse;
import com.warehouse.outbound.dto.CreateOutboundOrderRequest;
import com.warehouse.outbound.dto.OutboundItemRequest;
import com.warehouse.outbound.service.OutboundOrderService;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.Statement;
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
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-that-is-long-enough-for-hs256",
        "app.google.oauth-enabled=false"
})
class OutboundOrderMysqlRollbackTest {
    private static final String SUFFIX = UUID.randomUUID().toString().replace("-", "").substring(0, 12);

    @Autowired private JdbcTemplate jdbc;
    @Autowired private OutboundOrderService outboundOrderService;
    @Autowired private DashboardRepository dashboardRepository;

    private String email;
    private String customerCode;
    private String firstSku;
    private String secondSku;
    private Long customerId;
    private Long firstProductId;
    private Long secondProductId;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", OutboundOrderMysqlRollbackTest::testDatabaseUrl);
        registry.add("spring.datasource.username", () -> System.getProperty("mysql.integration.username", "root"));
        registry.add("spring.datasource.password", () -> System.getProperty("mysql.integration.password", ""));
    }

    private static String testDatabaseUrl() {
        String url = System.getProperty("mysql.integration.url");
        if (url == null || !url.contains("warehouse_db_test")) {
            throw new IllegalStateException("Rollback integration test must use warehouse_db_test");
        }
        return url;
    }

    @BeforeEach
    void insertIsolatedFixture() {
        email = "be2-rollback-" + SUFFIX + "@example.test";
        customerCode = "BE2-" + SUFFIX;
        firstSku = "BE2A-" + SUFFIX;
        secondSku = "BE2B-" + SUFFIX;
        LocalDateTime now = LocalDateTime.now();
        jdbc.update("INSERT INTO users (full_name, email, role, status, created_at) VALUES (?, ?, 'CUSTOMER', 'ACTIVE', ?)",
                "BE2 rollback test", email, now);
        Long userId = jdbc.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);
        jdbc.update("INSERT INTO customers (user_id, customer_code, business_name, phone, address, service_package, capacity_m3, created_at) "
                        + "VALUES (?, ?, ?, ?, ?, 'STANDARD', 100.00, ?)",
                userId, customerCode, "BE2 rollback test " + SUFFIX, "0900000000", "Test address", now);
        customerId = jdbc.queryForObject("SELECT id FROM customers WHERE customer_code = ?", Long.class, customerCode);
        firstProductId = insertProduct(customerId, firstSku, new BigDecimal("0.250000"), now);
        secondProductId = insertProduct(customerId, secondSku, new BigDecimal("0.500000"), now);
        insertInventory(customerId, firstProductId, new BigDecimal("10.000"), now);
        insertInventory(customerId, secondProductId, new BigDecimal("1.000"), now);
    }

    @AfterEach
    void removeIsolatedFixture() {
        if (customerId != null) {
            jdbc.update("DELETE FROM outbound_order_items WHERE order_id IN "
                    + "(SELECT id FROM outbound_orders WHERE customer_id = ?)", customerId);
            jdbc.update("DELETE FROM outbound_orders WHERE customer_id = ?", customerId);
            jdbc.update("DELETE FROM inventory WHERE customer_id = ?", customerId);
            jdbc.update("DELETE FROM products WHERE customer_id = ?", customerId);
            jdbc.update("DELETE FROM customers WHERE id = ?", customerId);
        }
        if (email != null) jdbc.update("DELETE FROM users WHERE email = ?", email);
    }

    @Test
    void insufficientLaterSkuRollsBackOrderAndEarlierInventoryReservation() {
        CreateOutboundOrderRequest request = new CreateOutboundOrderRequest(
                "Receiver", "0900000000", "Test address", PaymentMethod.NO_COLLECTION, null, null, null,
                List.of(new OutboundItemRequest(firstProductId, new BigDecimal("2.000")),
                        new OutboundItemRequest(secondProductId, new BigDecimal("2.000"))));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> outboundOrderService.create(email, request));

        assertEquals("INSUFFICIENT_STOCK", exception.getCode());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbound_orders WHERE customer_id = ?", Integer.class, customerId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM outbound_order_items i JOIN outbound_orders o ON o.id = i.order_id "
                        + "WHERE o.customer_id = ?", Integer.class, customerId));
        assertEquals(0, jdbc.queryForObject(
                "SELECT allocated_quantity FROM inventory WHERE customer_id = ? AND product_id = ?",
                BigDecimal.class, customerId, firstProductId).compareTo(BigDecimal.ZERO));
        assertEquals(0, jdbc.queryForObject(
                "SELECT quantity FROM inventory WHERE customer_id = ? AND product_id = ?",
                BigDecimal.class, customerId, firstProductId).compareTo(new BigDecimal("10.000")));
    }

    @Test
    void customerDashboardAggregatesOnlyItsOwnInventoryRows() {
        CustomerDashboardResponse response = dashboardRepository.getCustomerOverview(customerId);

        assertEquals(0, response.usedM3().compareTo(new BigDecimal("3.000000")));
        assertEquals(0, response.capacityM3().compareTo(new BigDecimal("100.00")));
        assertEquals(0, response.usedPercent().compareTo(new BigDecimal("3.00")));
        assertEquals(0, response.totalOnHand().compareTo(new BigDecimal("11.000")));
        assertEquals(0, response.totalAvailable().compareTo(new BigDecimal("11.000")));
        assertEquals(0, response.totalAllocated().compareTo(BigDecimal.ZERO));
        assertEquals(2, response.skuCount());
        assertEquals(0, response.activeInboundCount());
        assertEquals(0, response.unpaidInvoiceCount());
    }

    private Long insertProduct(Long ownerId, String sku, BigDecimal volumeM3, LocalDateTime createdAt) {
        KeyHolder key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement statement = connection.prepareStatement(
                    "INSERT INTO products (customer_id, sku, name, unit, volume_m3, status, created_at) "
                            + "VALUES (?, ?, ?, 'box', ?, 'ACTIVE', ?)", Statement.RETURN_GENERATED_KEYS);
            statement.setLong(1, ownerId);
            statement.setString(2, sku);
            statement.setString(3, sku + " product");
            statement.setBigDecimal(4, volumeM3);
            statement.setObject(5, createdAt);
            return statement;
        }, key);
        return key.getKey().longValue();
    }

    private void insertInventory(Long ownerId, Long productId, BigDecimal quantity, LocalDateTime updatedAt) {
        jdbc.update("INSERT INTO inventory (customer_id, product_id, quantity, allocated_quantity, updated_at) "
                        + "VALUES (?, ?, ?, 0, ?)",
                ownerId, productId, quantity, updatedAt);
    }
}
