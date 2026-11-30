package com.warehouse.inventory.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.inventory.dto.UpdateInventoryLocationRequest;
import com.warehouse.inventory.model.Inventory;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.repository.InventoryProjection;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class InventoryServiceImplTest {
    private final InventoryRepository inventoryRepository = mock(InventoryRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final InventoryServiceImpl service = new InventoryServiceImpl(
            inventoryRepository,
            customerRepository,
            productRepository,
            userRepository,
            mock(com.warehouse.inventory.service.InventoryMovementRecorder.class),
            jdbc);

    @Test
    void updatesLocationWithoutChangingStockQuantities() {
        Inventory inventory = new Inventory();
        inventory.setQuantity(new BigDecimal("12"));
        inventory.setAllocatedQuantity(new BigDecimal("3"));
        when(inventoryRepository.findById(10L)).thenReturn(Optional.of(inventory));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(java.util.Map.of(
                "id", 7L, "zone_code", "A", "status", "ACTIVE", "capacity_m3", new BigDecimal("1000"))));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(BigDecimal.class), any())).thenReturn(BigDecimal.ONE);
        InventoryProjection projection = mock(InventoryProjection.class);
        when(projection.getStockStatus()).thenReturn("LOW");
        when(inventoryRepository.findInventoryViewById(10L)).thenReturn(Optional.of(projection));

        service.updateLocation(10L, new UpdateInventoryLocationRequest(" za-r04-s02-b12 "));

        assertEquals("ZA-R04-S02-B12", inventory.getLocationCode());
        assertEquals(new BigDecimal("12"), inventory.getQuantity());
        assertEquals(new BigDecimal("3"), inventory.getAllocatedQuantity());
        verify(inventoryRepository).save(inventory);
    }

    @Test
    void rejectsMalformedLocationWithoutSaving() {
        Inventory inventory = new Inventory();
        inventory.setQuantity(new BigDecimal("12"));
        inventory.setAllocatedQuantity(new BigDecimal("3"));
        when(inventoryRepository.findById(10L)).thenReturn(Optional.of(inventory));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.updateLocation(10L, new UpdateInventoryLocationRequest("A-01")));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        verify(inventoryRepository, never()).save(inventory);
    }

    @Test
    void customerCannotReadInventoryOwnedByAnotherCustomer() {
        User user = new User();
        user.setId(5L);
        var customer = mock(com.warehouse.customer.model.Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(inventoryRepository.findDetailByProductId(13L, 2L)).thenReturn(Optional.empty());
        var product = mock(com.warehouse.product.repository.ProductProjection.class);
        when(product.getCustomerId()).thenReturn(999L);
        when(productRepository.findProductViewById(13L)).thenReturn(Optional.of(product));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.getProductInventory(
                        13L, "owner@example.com", com.warehouse.common.enums.UserRole.CUSTOMER.name()));

        assertEquals("PRODUCT_ACCESS_DENIED", exception.getCode());
    }

    @Test
    void mapsRepositoryFiltersAndPaginationToApiPageContract() {
        InventoryProjection projection = mock(InventoryProjection.class);
        when(projection.getStockStatus()).thenReturn("SAFE");
        PageRequest request = PageRequest.of(1, 2);
        when(inventoryRepository.searchInventory(null, null, "LOW", "A", request))
                .thenReturn(new PageImpl<>(List.of(projection), request, 5));

        var page = service.getInventory(" ", null, "low", "a", request);

        assertEquals(1, page.page());
        assertEquals(2, page.size());
        assertEquals(5, page.totalElements());
        assertEquals(3, page.totalPages());
        assertEquals(1, page.content().size());
        verify(inventoryRepository).searchInventory(null, null, "LOW", "A", request);
    }

    @Test
    void rejectsPageSizesOutsideTheSupportedRangeBeforeQuerying() {
        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.getInventory(null, null, null, null, PageRequest.of(0, 101)));

        assertEquals("INVALID_REQUEST", exception.getCode());
        verify(inventoryRepository, never()).searchInventory(
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any());
    }
}
