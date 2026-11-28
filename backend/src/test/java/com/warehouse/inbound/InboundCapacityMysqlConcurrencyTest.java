package com.warehouse.inbound;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.warehouse.common.enums.InboundTimeSlot;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.inbound.dto.CreateInboundReceiptRequest;
import com.warehouse.inbound.dto.InboundItemRequest;
import com.warehouse.inbound.service.InboundReceiptService;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*")
class InboundCapacityMysqlConcurrencyTest {
    @Autowired
    private InboundReceiptService inboundReceiptService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void repeatableReadKeepsAnOldCapacitySnapshotAfterWaitingForCustomerLock() throws Exception {
        assertEquals(0, readAfterLockWait(Connection.TRANSACTION_REPEATABLE_READ).compareTo(BigDecimal.ZERO));
    }

    @Test
    void readCommittedSeesCapacityReservationAfterWaitingForCustomerLock() throws Exception {
        assertEquals(0, readAfterLockWait(Connection.TRANSACTION_READ_COMMITTED)
                .compareTo(new BigDecimal("1.00")));
    }

    @Test
    void concurrentInboundCreationsDoNotExceedCustomerCapacity() throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String email = "capacity-" + suffix + "@example.test";
        Long userId = null;
        Long customerId = null;
        Long productId = null;
        ExecutorService executor = Executors.newFixedThreadPool(2);
        try {
            LocalDateTime now = LocalDateTime.now();
            jdbcTemplate.update(
                    """
                    INSERT INTO users (full_name, email, login_method, role, status, email_verified, created_at)
                    VALUES (?, ?, 'EMAIL', 'CUSTOMER', 'ACTIVE', TRUE, ?)
                    """,
                    "Capacity Test",
                    email,
                    now);
            userId = jdbcTemplate.queryForObject(
                    "SELECT id FROM users WHERE email = ?", Long.class, email);

            String customerCode = "T-" + suffix.substring(0, 20);
            jdbcTemplate.update(
                    """
                    INSERT INTO customers
                        (user_id, customer_code, business_name, phone, address, service_package, capacity_m3, created_at)
                    VALUES (?, ?, 'Capacity Test', '0000000000', 'Test address', 'STANDARD', 1.00, ?)
                    """,
                    userId,
                    customerCode,
                    now);
            customerId = jdbcTemplate.queryForObject(
                    "SELECT id FROM customers WHERE user_id = ?", Long.class, userId);

            String sku = "T-" + suffix.substring(0, 30);
            jdbcTemplate.update(
                    """
                    INSERT INTO products
                        (customer_id, sku, name, unit, length_cm, width_cm, height_cm, volume_m3, status, created_at)
                    VALUES (?, ?, 'Capacity Test Product', 'unit', 1, 1, 1, 0.600000, 'ACTIVE', ?)
                    """,
                    customerId,
                    sku,
                    now);
            productId = jdbcTemplate.queryForObject(
                    "SELECT id FROM products WHERE customer_id = ? AND sku = ?", Long.class, customerId, sku);

            CountDownLatch ready = new CountDownLatch(2);
            CountDownLatch start = new CountDownLatch(1);
            final Long requestProductId = productId;
            java.util.concurrent.Callable<String> createReceipt = () -> {
                ready.countDown();
                if (!start.await(10, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("Concurrent receipt test did not start");
                }
                try {
                    inboundReceiptService.create(
                            email,
                            UserRole.CUSTOMER.name(),
                            new CreateInboundReceiptRequest(
                                    null,
                                    LocalDateTime.now().plusDays(1),
                                    null,
                                    InboundTimeSlot.MORNING,
                                    null,
                                    List.of(new InboundItemRequest(requestProductId, BigDecimal.ONE))));
                    return "CREATED";
                } catch (BusinessException exception) {
                    return exception.getCode();
                }
            };

            Future<String> first = executor.submit(createReceipt);
            Future<String> second = executor.submit(createReceipt);
            assertTrue(ready.await(10, TimeUnit.SECONDS), "Both receipt requests must be ready");
            start.countDown();
            List<String> outcomes = List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));

            Assertions.assertEquals(1, outcomes.stream().filter("CREATED"::equals).count());
            Assertions.assertEquals(1, outcomes.stream().filter("CAPACITY_EXCEEDED"::equals).count());
            assertEquals(
                    1,
                    jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM inbound_receipts WHERE customer_id = ? AND status = 'SCHEDULED'",
                            Integer.class,
                            customerId));
        } finally {
            executor.shutdownNow();
            if (customerId != null) {
                jdbcTemplate.update(
                        """
                        DELETE FROM inbound_receipt_items
                        WHERE receipt_id IN (SELECT id FROM inbound_receipts WHERE customer_id = ?)
                        """,
                        customerId);
                jdbcTemplate.update("DELETE FROM inbound_receipts WHERE customer_id = ?", customerId);
            }
            if (productId != null) {
                jdbcTemplate.update("DELETE FROM products WHERE id = ?", productId);
            }
            if (customerId != null) {
                jdbcTemplate.update("DELETE FROM customers WHERE id = ?", customerId);
            }
            if (userId != null) {
                jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
            }
        }
    }

    @Test
    void confirmRollsBackInventoryChangesWhenALaterOperationFails() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String email = "rollback-" + suffix + "@example.test";
        Long userId = null;
        Long customerId = null;
        Long productId = null;
        Long receiptId = null;
        LocalDateTime now = LocalDateTime.now();
        try {
            jdbcTemplate.update(
                    """
                    INSERT INTO users (full_name, email, login_method, role, status, email_verified, created_at)
                    VALUES (?, ?, 'EMAIL', 'WAREHOUSE_STAFF', 'ACTIVE', TRUE, ?)
                    """,
                    "Inbound Rollback Test",
                    email,
                    now);
            userId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);

            String customerCode = "R-" + suffix.substring(0, 24);
            jdbcTemplate.update(
                    """
                    INSERT INTO customers
                        (user_id, customer_code, business_name, phone, address, service_package, capacity_m3, created_at)
                    VALUES (?, ?, 'Inbound Rollback Test', '0000000000', 'Test address', 'STANDARD', 10.00, ?)
                    """,
                    userId,
                    customerCode,
                    now);
            customerId = jdbcTemplate.queryForObject(
                    "SELECT id FROM customers WHERE user_id = ?", Long.class, userId);

            String sku = "R-" + suffix.substring(0, 30);
            jdbcTemplate.update(
                    """
                    INSERT INTO products
                        (customer_id, sku, name, unit, length_cm, width_cm, height_cm, volume_m3, status, created_at)
                    VALUES (?, ?, 'Inbound Rollback Product', 'unit', 1, 1, 1, 0.010000, 'ACTIVE', ?)
                    """,
                    customerId,
                    sku,
                    now);
            productId = jdbcTemplate.queryForObject(
                    "SELECT id FROM products WHERE customer_id = ? AND sku = ?", Long.class, customerId, sku);

            String receiptCode = "R-" + suffix;
            jdbcTemplate.update(
                    """
                    INSERT INTO inbound_receipts
                        (receipt_code, customer_id, created_by, status, expected_at, created_at)
                    VALUES (?, ?, ?, 'RECEIVING', ?, ?)
                    """,
                    receiptCode,
                    customerId,
                    userId,
                    now.plusDays(1),
                    now);
            receiptId = jdbcTemplate.queryForObject(
                    "SELECT id FROM inbound_receipts WHERE receipt_code = ?", Long.class, receiptCode);
            jdbcTemplate.update(
                    """
                    INSERT INTO inbound_receipt_items
                        (receipt_id, product_id, expected_quantity, actual_quantity, damaged_quantity, location_code)
                    VALUES (?, ?, 2.000, 2.000, 0.000, 'ZA-R01-S01-B01')
                    """,
                    receiptId,
                    productId);

            Long testedReceiptId = receiptId;
            String missingStaffEmail = "missing-" + email;
            com.warehouse.common.exception.BusinessException exception = Assertions.assertThrows(
                    com.warehouse.common.exception.BusinessException.class,
                    () -> inboundReceiptService.confirm(testedReceiptId, missingStaffEmail));
            Assertions.assertEquals("UNAUTHENTICATED", exception.getCode());
            Assertions.assertEquals(
                    0,
                    jdbcTemplate.queryForObject(
                            "SELECT COUNT(*) FROM inventory WHERE customer_id = ? AND product_id = ?",
                            Integer.class,
                            customerId,
                            productId));
            Assertions.assertEquals(
                    "RECEIVING",
                    jdbcTemplate.queryForObject(
                            "SELECT status FROM inbound_receipts WHERE id = ?", String.class, receiptId));
        } finally {
            if (receiptId != null) {
                jdbcTemplate.update("DELETE FROM inbound_receipt_items WHERE receipt_id = ?", receiptId);
                jdbcTemplate.update("DELETE FROM inbound_receipts WHERE id = ?", receiptId);
            }
            if (customerId != null) {
                jdbcTemplate.update("DELETE FROM inventory WHERE customer_id = ?", customerId);
                jdbcTemplate.update("DELETE FROM products WHERE customer_id = ?", customerId);
                jdbcTemplate.update("DELETE FROM customers WHERE id = ?", customerId);
            }
            if (userId != null) {
                jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
            }
        }
    }

    private BigDecimal readAfterLockWait(int isolationLevel) throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String customersTable = "capacity_test_customers_" + suffix;
        String reservationsTable = "capacity_test_reservations_" + suffix;
        createTables(customersTable, reservationsTable);

        ExecutorService executor = Executors.newSingleThreadExecutor();
        try (Connection writer = openConnection()) {
            writer.setAutoCommit(false);
            lockCustomer(writer, customersTable);

            CountDownLatch snapshotCreated = new CountDownLatch(1);
            CountDownLatch lockRequested = new CountDownLatch(1);
            Future<BigDecimal> readerResult = executor.submit(() -> {
                try (Connection reader = openConnection()) {
                    reader.setTransactionIsolation(isolationLevel);
                    reader.setAutoCommit(false);
                    sumReservations(reader, reservationsTable);
                    snapshotCreated.countDown();
                    lockRequested.countDown();
                    lockCustomer(reader, customersTable);
                    BigDecimal result = sumReservations(reader, reservationsTable);
                    reader.commit();
                    return result;
                }
            });

            assertTrue(snapshotCreated.await(5, TimeUnit.SECONDS), "Reader did not establish its snapshot");
            assertTrue(lockRequested.await(5, TimeUnit.SECONDS), "Reader did not request the customer lock");
            Thread.sleep(100);
            insertReservation(writer, reservationsTable);
            writer.commit();
            return readerResult.get(5, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
            dropTables(customersTable, reservationsTable);
        }
    }

    private void createTables(String customersTable, String reservationsTable) throws SQLException {
        try (Connection connection = openConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE " + customersTable
                    + " (id BIGINT PRIMARY KEY) ENGINE=InnoDB");
            statement.execute("CREATE TABLE " + reservationsTable
                    + " (customer_id BIGINT NOT NULL, volume DECIMAL(12, 2) NOT NULL,"
                    + " INDEX (customer_id)) ENGINE=InnoDB");
            statement.executeUpdate("INSERT INTO " + customersTable + " (id) VALUES (1)");
        }
    }

    private void dropTables(String customersTable, String reservationsTable) throws SQLException {
        try (Connection connection = openConnection();
                Statement statement = connection.createStatement()) {
            statement.execute("DROP TABLE IF EXISTS " + reservationsTable);
            statement.execute("DROP TABLE IF EXISTS " + customersTable);
        }
    }

    private void lockCustomer(Connection connection, String customersTable) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT id FROM " + customersTable + " WHERE id = 1 FOR UPDATE");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("Test customer row is missing");
            }
        }
    }

    private BigDecimal sumReservations(Connection connection, String reservationsTable) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COALESCE(SUM(volume), 0) FROM " + reservationsTable + " WHERE customer_id = 1");
                ResultSet resultSet = statement.executeQuery()) {
            if (!resultSet.next()) {
                throw new SQLException("Reservation aggregate returned no row");
            }
            return resultSet.getBigDecimal(1);
        }
    }

    private void insertReservation(Connection connection, String reservationsTable) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "INSERT INTO " + reservationsTable + " (customer_id, volume) VALUES (1, 1.00)")) {
            statement.executeUpdate();
        }
    }

    private Connection openConnection() throws SQLException {
        String url = System.getProperty("mysql.integration.url");
        String username = System.getProperty("mysql.integration.username", "root");
        String password = System.getProperty("mysql.integration.password", "");
        return DriverManager.getConnection(url, username, password);
    }
}
