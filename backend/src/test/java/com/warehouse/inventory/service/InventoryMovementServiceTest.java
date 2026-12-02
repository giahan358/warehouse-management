package com.warehouse.inventory.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inventory.dto.InventoryMovementResponse;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class InventoryMovementServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final InventoryMovementService service =
            new InventoryMovementService(jdbc, userRepository, customerRepository);

    @Test
    void adminCanReadPagedMovementsAndMapDatabaseRows() throws Exception {
        LocalDateTime occurredAt = LocalDateTime.of(2025, 4, 5, 10, 30);
        ResultSet row = mock(ResultSet.class);
        when(row.getLong("id")).thenReturn(30L);
        when(row.getLong("product_id")).thenReturn(12L);
        when(row.getString("sku")).thenReturn("SKU-12");
        when(row.getString("name")).thenReturn("Product 12");
        when(row.getString("movement_type")).thenReturn("RECEIVE");
        when(row.getBigDecimal("quantity_delta")).thenReturn(new BigDecimal("5"));
        when(row.getBigDecimal("quantity_before")).thenReturn(BigDecimal.ZERO);
        when(row.getBigDecimal("quantity_after")).thenReturn(new BigDecimal("5"));
        when(row.getString("location_from")).thenReturn(null);
        when(row.getString("location_to")).thenReturn("ZA-R01-S01-B01");
        when(row.getString("reference_type")).thenReturn("INBOUND");
        when(row.getObject("reference_id")).thenReturn(44L);
        when(row.getString("note")).thenReturn("received");
        when(row.getTimestamp("occurred_at")).thenReturn(Timestamp.valueOf(occurredAt));
        when(row.getString("full_name")).thenReturn("Warehouse operator");
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(1L);
        when(jdbc.query(
                        anyString(),
                        org.mockito.ArgumentMatchers.<RowMapper<InventoryMovementResponse>>any(),
                        any(Object[].class)))
                .thenAnswer(invocation -> {
                    RowMapper<InventoryMovementResponse> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(row, 0));
                });

        var response = service.get(
                12L,
                "admin@example.com",
                "ADMIN",
                LocalDate.of(2025, 4, 1),
                LocalDate.of(2025, 4, 30),
                "RECEIVE",
                0,
                20);

        assertEquals(1, response.totalElements());
        assertEquals(1, response.content().size());
        assertEquals(30L, response.content().get(0).id());
        assertEquals("SKU-12", response.content().get(0).sku());
        assertEquals(new BigDecimal("5"), response.content().get(0).delta());
        assertEquals(occurredAt, response.content().get(0).time());
    }

    @Test
    void customerMovementQueryRequiresAccountAndCustomerProfile() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        BusinessException missingUser = assertThrows(
                BusinessException.class,
                () -> service.get(12L, "missing@example.com", "CUSTOMER", null, null, null, 0, 20));
        assertEquals("UNAUTHENTICATED", missingUser.getCode());

        User user = new User();
        user.setId(7L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.empty());
        BusinessException missingProfile = assertThrows(
                BusinessException.class,
                () -> service.get(12L, "owner@example.com", "CUSTOMER", null, null, null, 0, 20));
        assertEquals("CUSTOMER_PROFILE_NOT_FOUND", missingProfile.getCode());
    }

    @Test
    void movementQueryRejectsInvalidPageBounds() {
        assertThrows(
                BusinessException.class,
                () -> service.get(12L, "admin@example.com", "ADMIN", null, null, null, -1, 20));
        assertThrows(
                BusinessException.class,
                () -> service.get(12L, "admin@example.com", "ADMIN", null, null, null, 0, 0));
        assertThrows(
                BusinessException.class,
                () -> service.get(12L, "admin@example.com", "ADMIN", null, null, null, 0, 101));
    }
}
