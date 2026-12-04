package com.warehouse.inventory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.repository.InventorySummaryProjection;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*")
class InventoryMysqlQueryTest {
    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private MockMvc mockMvc;

    @Test
    void nativeInventoryFiltersSummariesAndApiPaginationMatchTestRows() throws Exception {
        Fixture fixture = createFixture();
        try {
            assertStatusCount(fixture.customerId(), "OUT_OF_STOCK", 1);
            assertStatusCount(fixture.customerId(), "LOW", 1);
            assertStatusCount(fixture.customerId(), "NEAR_EXPIRY", 1);
            assertStatusCount(fixture.customerId(), "SAFE", 1);

            InventorySummaryProjection summary = inventoryRepository.getAdminSummary(fixture.customerId());
            assertEquals(4, summary.getTotal());
            assertEquals(1, summary.getSafe());
            assertEquals(1, summary.getLow());
            assertEquals(1, summary.getOutOfStock());
            assertEquals(1, summary.getNearExpiry());

            InventorySummaryProjection customerSummary =
                    inventoryRepository.getCustomerSummary(fixture.customerId());
            assertEquals(0, new BigDecimal("307").compareTo(customerSummary.getTotalOnHand()));
            assertEquals(0, new BigDecimal("302").compareTo(customerSummary.getTotalAvailable()));
            assertEquals(0, new BigDecimal("5").compareTo(customerSummary.getTotalAllocated()));
            assertEquals(4, customerSummary.getSkuCount());
            assertEquals(0, new BigDecimal("3.07").compareTo(customerSummary.getUsedM3()));

            var firstPage = inventoryRepository.searchInventory(
                    fixture.customerId(),
                    "inv-" + fixture.suffix(),
                    null,
                    "A",
                    org.springframework.data.domain.PageRequest.of(0, 2));
            assertEquals(4, firstPage.getTotalElements());
            assertEquals(2, firstPage.getTotalPages());
            assertEquals(2, firstPage.getContent().size());

            for (var row : firstPage.getContent()) {
                var expectedVolume = row.getOnHand().multiply(new BigDecimal("0.01"));
                assertEquals(0, expectedVolume.compareTo(row.getOccupiedVolumeM3()));
                var detail = inventoryRepository.findInventoryViewById(row.getInventoryId()).orElseThrow();
                assertEquals(0, expectedVolume.compareTo(detail.getOccupiedVolumeM3()));
            }

            // Reserved goods still occupy physical space in the warehouse.
            var reserved = inventoryRepository.searchInventory(fixture.customerId(), null, "OUT_OF_STOCK", "A",
                    org.springframework.data.domain.PageRequest.of(0, 10)).getContent().get(0);
            assertEquals(0, new BigDecimal("0.05").compareTo(reserved.getOccupiedVolumeM3()));

            mockMvc.perform(get("/api/v1/inventory")
                            .param("customerId", fixture.customerId().toString())
                            .param("stockStatus", "near_expiry")
                            .param("zone", "a")
                            .param("page", "0")
                            .param("size", "2")
                            .with(warehouseStaffJwt()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.page").value(0))
                    .andExpect(jsonPath("$.data.size").value(2))
                    .andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.totalPages").value(1))
                    .andExpect(jsonPath("$.data.content[0].stockStatus").value("NEAR_EXPIRY"))
                    .andExpect(jsonPath("$.data.content[0].occupiedVolumeM3").value(1.01));
        } finally {
            deleteFixture(fixture);
        }
    }

    private void assertStatusCount(Long customerId, String status, long expectedCount) {
        var page = inventoryRepository.searchInventory(
                customerId,
                null,
                status,
                "A",
                org.springframework.data.domain.PageRequest.of(0, 10));
        assertEquals(expectedCount, page.getTotalElements(), status);
        assertEquals(status, page.getContent().get(0).getStockStatus());
    }

    private Fixture createFixture() {
        String suffix = UUID.randomUUID().toString().replace("-", "");
        String email = "inventory-" + suffix + "@example.test";
        LocalDateTime now = LocalDateTime.now();
        Long userId = null;
        Long customerId = null;
        try {
            jdbcTemplate.update(
                    """
                    INSERT INTO users (full_name, email, login_method, role, status, email_verified, created_at)
                    VALUES (?, ?, 'EMAIL', 'CUSTOMER', 'ACTIVE', TRUE, ?)
                    """,
                    "Inventory Query Test",
                    email,
                    now);
            userId = jdbcTemplate.queryForObject("SELECT id FROM users WHERE email = ?", Long.class, email);

            String customerCode = "I-" + suffix.substring(0, 24);
            jdbcTemplate.update(
                    """
                    INSERT INTO customers
                        (user_id, customer_code, business_name, phone, address, service_package, capacity_m3, created_at)
                    VALUES (?, ?, 'Inventory Query Test', '0000000000', 'Test address', 'STANDARD', 10.00, ?)
                    """,
                    userId,
                    customerCode,
                    now);
            customerId = jdbcTemplate.queryForObject(
                    "SELECT id FROM customers WHERE user_id = ?", Long.class, userId);

            LocalDate today = jdbcTemplate.queryForObject(
                    "SELECT CURRENT_DATE", java.sql.Date.class).toLocalDate();
            insertInventory(customerId, suffix, 1, new BigDecimal("5"), new BigDecimal("5"), null, now);
            insertInventory(customerId, suffix, 2, new BigDecimal("100"), BigDecimal.ZERO, null, now);
            insertInventory(customerId, suffix, 3, new BigDecimal("101"), BigDecimal.ZERO, today.plusDays(20), now);
            insertInventory(customerId, suffix, 4, new BigDecimal("101"), BigDecimal.ZERO, today.plusDays(21), now);
            return new Fixture(suffix, userId, customerId);
        } catch (RuntimeException exception) {
            if (customerId != null) {
                deleteFixture(new Fixture(suffix, userId, customerId));
            } else if (userId != null) {
                jdbcTemplate.update("DELETE FROM users WHERE id = ?", userId);
            }
            throw exception;
        }
    }

    private void insertInventory(
            Long customerId,
            String suffix,
            int index,
            BigDecimal quantity,
            BigDecimal allocated,
            LocalDate expiryDate,
            LocalDateTime now) {
        String sku = "INV-" + suffix + "-" + index;
        jdbcTemplate.update(
                """
                INSERT INTO products
                    (customer_id, sku, name, unit, length_cm, width_cm, height_cm, volume_m3, status, created_at)
                VALUES (?, ?, ?, 'unit', 1, 1, 1, 0.010000, 'ACTIVE', ?)
                """,
                customerId,
                sku,
                "Inventory Query " + index,
                now);
        Long productId = jdbcTemplate.queryForObject(
                "SELECT id FROM products WHERE customer_id = ? AND sku = ?",
                Long.class,
                customerId,
                sku);
        jdbcTemplate.update(
                """
                INSERT INTO inventory
                    (customer_id, product_id, quantity, allocated_quantity, location_code, expiry_date, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """,
                customerId,
                productId,
                quantity,
                allocated,
                "ZA-R01-S01-B0" + index,
                expiryDate,
                now);
    }

    private void deleteFixture(Fixture fixture) {
        jdbcTemplate.update("DELETE FROM inventory WHERE customer_id = ?", fixture.customerId());
        jdbcTemplate.update("DELETE FROM products WHERE customer_id = ?", fixture.customerId());
        jdbcTemplate.update("DELETE FROM customers WHERE id = ?", fixture.customerId());
        jdbcTemplate.update("DELETE FROM users WHERE id = ?", fixture.userId());
    }

    private RequestPostProcessor warehouseStaffJwt() {
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt()
                .authorities(new SimpleGrantedAuthority("ROLE_WAREHOUSE_STAFF"));
    }

    private record Fixture(String suffix, Long userId, Long customerId) {
    }
}
