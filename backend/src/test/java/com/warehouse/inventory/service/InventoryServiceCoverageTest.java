package com.warehouse.inventory.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.repository.InventoryProjection;
import com.warehouse.inventory.repository.InventoryDetailProjection;
import com.warehouse.inventory.repository.InventorySummaryProjection;
import com.warehouse.inventory.dto.UpdateInventoryLocationRequest;
import com.warehouse.inventory.model.Inventory;
import com.warehouse.product.repository.ProductProjection;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class InventoryServiceCoverageTest {
    private final InventoryRepository inventoryRepository = mock(InventoryRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final InventoryMovementRecorder movementRecorder = mock(InventoryMovementRecorder.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final InventoryServiceImpl service = new InventoryServiceImpl(
            inventoryRepository,
            customerRepository,
            productRepository,
            userRepository,
            movementRecorder,
            jdbc);

    @Test
    void adminSummaryValidatesCustomerAndMapsCounts() {
        when(customerRepository.existsById(404L)).thenReturn(false);
        BusinessException missing = assertThrows(
                BusinessException.class, () -> service.getAdminSummary(404L));
        assertEquals("CUSTOMER_NOT_FOUND", missing.getCode());

        when(customerRepository.existsById(5L)).thenReturn(true);
        InventorySummaryProjection summary = mock(InventorySummaryProjection.class);
        when(summary.getTotal()).thenReturn(10L);
        when(summary.getSafe()).thenReturn(4L);
        when(summary.getLow()).thenReturn(3L);
        when(summary.getOutOfStock()).thenReturn(2L);
        when(summary.getNearExpiry()).thenReturn(1L);
        when(inventoryRepository.getAdminSummary(5L)).thenReturn(summary);

        var result = service.getAdminSummary(5L);

        assertEquals(10L, result.total());
        assertEquals(4L, result.safe());
        assertEquals(3L, result.low());
        assertEquals(2L, result.outOfStock());
        assertEquals(1L, result.nearExpiry());
    }

    @Test
    void customerInventoryUsesOwnCustomerAndNormalizedFilters() {
        User user = new User();
        user.setId(7L);
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 5L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(customer));
        var pageable = PageRequest.of(0, 10);
        InventoryProjection projection = mock(InventoryProjection.class);
        when(projection.getCategory()).thenReturn("OTHER");
        when(projection.getStockStatus()).thenReturn("SAFE");
        when(inventoryRepository.searchInventory(5L, "SKU", "LOW", null, pageable))
                .thenReturn(new PageImpl<>(List.of(projection), pageable, 1));

        var response = service.getMyInventory("owner@example.com", " SKU ", " low ", pageable);

        assertEquals(1, response.totalElements());
        assertEquals(com.warehouse.common.enums.ProductCategory.OTHER, response.content().get(0).category());
        assertEquals(com.warehouse.common.enums.StockStatus.SAFE, response.content().get(0).stockStatus());
        verify(inventoryRepository).searchInventory(5L, "SKU", "LOW", null, pageable);
    }

    @Test
    void customerSummaryConvertsNullAmountsToZeroAndIncludesCapacity() {
        User user = new User();
        user.setId(7L);
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 5L);
        customer.setCapacityM3(new BigDecimal("25"));
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(customer));
        InventorySummaryProjection summary = mock(InventorySummaryProjection.class);
        when(summary.getSkuCount()).thenReturn(2L);
        when(inventoryRepository.getCustomerSummary(5L)).thenReturn(summary);

        var response = service.getMySummary("owner@example.com");

        assertEquals(BigDecimal.ZERO, response.totalOnHand());
        assertEquals(BigDecimal.ZERO, response.totalAvailable());
        assertEquals(BigDecimal.ZERO, response.totalAllocated());
        assertEquals(BigDecimal.ZERO, response.usedM3());
        assertEquals(new BigDecimal("25"), response.capacityM3());
        assertEquals(2L, response.skuCount());
    }

    @Test
    void inventoryDetailForProductWithoutInventoryReturnsEmptyProductView() {
        ProductProjection product = mock(ProductProjection.class);
        when(product.getName()).thenReturn("No stock yet");
        when(inventoryRepository.findDetailByProductId(10L, null)).thenReturn(Optional.empty());
        when(productRepository.findProductViewById(10L)).thenReturn(Optional.of(product));

        var response = service.getProductInventory(10L, "admin@example.com", "ADMIN");

        assertEquals(10L, response.productId());
        assertEquals("No stock yet", response.productName());
        verify(userRepository, never()).findByEmailIgnoreCase("admin@example.com");
    }

    @Test
    void inventoryDetailMapsExistingStockProjection() {
        InventoryDetailProjection detail = mock(InventoryDetailProjection.class);
        when(detail.getProductId()).thenReturn(10L);
        when(detail.getProductName()).thenReturn("Stored product");
        when(detail.getQuantity()).thenReturn(new BigDecimal("8"));
        when(detail.getAllocated()).thenReturn(new BigDecimal("2"));
        when(detail.getAvailable()).thenReturn(new BigDecimal("6"));
        when(detail.getLocationCode()).thenReturn("ZA-R01-S01-B01");
        when(inventoryRepository.findDetailByProductId(10L, null)).thenReturn(Optional.of(detail));

        var response = service.getProductInventory(10L, "admin@example.com", "ADMIN");

        assertEquals(10L, response.productId());
        assertEquals("Stored product", response.productName());
        assertEquals(new BigDecimal("8"), response.quantity());
        assertEquals(new BigDecimal("6"), response.available());
    }

    @Test
    void inventorySearchNormalizesZoneAndRejectsInvalidPageOrZone() {
        var pageable = PageRequest.of(0, 10);
        InventoryProjection projection = mock(InventoryProjection.class);
        when(projection.getCategory()).thenReturn("OTHER");
        when(projection.getStockStatus()).thenReturn("SAFE");
        when(inventoryRepository.searchInventory(null, "SKU", "LOW", "A", pageable))
                .thenReturn(new PageImpl<>(List.of(projection), pageable, 1));

        var response = service.getInventory(" SKU ", null, "low", " a ", pageable);
        assertEquals(1, response.totalElements());
        assertEquals(com.warehouse.common.enums.ProductCategory.OTHER, response.content().get(0).category());
        assertThrows(
                BusinessException.class,
                () -> service.getInventory(null, null, null, "AA", pageable));
        assertThrows(
                BusinessException.class,
                () -> service.getInventory(null, null, null, null, PageRequest.of(0, 101)));
    }

    @Test
    void customerInventoryRequiresAnAccountAndCustomerProfile() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        assertThrows(
                BusinessException.class,
                () -> service.getMyInventory("missing@example.com", null, null, PageRequest.of(0, 10)));

        User user = new User();
        user.setId(7L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.empty());
        assertThrows(
                BusinessException.class,
                () -> service.getMySummary("owner@example.com"));
    }

    @Test
    void customerCannotReadAnotherCustomersInventoryDetail() {
        User user = new User();
        user.setId(7L);
        Customer owner = new Customer();
        ReflectionTestUtils.setField(owner, "id", 5L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(owner));
        when(inventoryRepository.findDetailByProductId(10L, 5L)).thenReturn(Optional.empty());
        ProductProjection product = mock(ProductProjection.class);
        when(product.getCustomerId()).thenReturn(6L);
        when(productRepository.findProductViewById(10L)).thenReturn(Optional.of(product));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.getProductInventory(10L, "owner@example.com", "CUSTOMER"));

        assertEquals("PRODUCT_ACCESS_DENIED", exception.getCode());
    }

    @Test
    void locationUpdateValidatesPatternZoneAndCapacityBeforePersisting() {
        Inventory inventory = inventory(8L, 3L, "ZA-R01-S01-B01");
        when(inventoryRepository.findById(8L)).thenReturn(Optional.of(inventory));
        assertThrows(
                BusinessException.class,
                () -> service.updateLocation(8L, new UpdateInventoryLocationRequest("bad")));

        when(jdbc.queryForList(
                        org.mockito.ArgumentMatchers.contains("SELECT id,zone_code,status,capacity_m3"),
                        org.mockito.ArgumentMatchers.eq(4L)))
                .thenReturn(List.of(Map.of(
                        "id", 4L, "zone_code", "A", "status", "ACTIVE",
                        "capacity_m3", new BigDecimal("100"))));
        when(jdbc.queryForObject(
                        org.mockito.ArgumentMatchers.contains("warehouse_locations"),
                        org.mockito.ArgumentMatchers.eq(Integer.class),
                        org.mockito.ArgumentMatchers.eq("ZA-R04-S02-B12"),
                        org.mockito.ArgumentMatchers.eq(4L)))
                .thenReturn(1);
        when(jdbc.queryForObject(
                        org.mockito.ArgumentMatchers.contains("SELECT quantity*COALESCE"),
                        org.mockito.ArgumentMatchers.eq(BigDecimal.class),
                        org.mockito.ArgumentMatchers.eq(8L)))
                .thenReturn(new BigDecimal("2"));
        when(jdbc.queryForObject(
                        org.mockito.ArgumentMatchers.contains("SELECT COALESCE(SUM"),
                        org.mockito.ArgumentMatchers.eq(BigDecimal.class),
                        org.mockito.ArgumentMatchers.eq(4L)))
                .thenReturn(new BigDecimal("100"));

        BusinessException capacity = assertThrows(
                BusinessException.class,
                () -> service.updateLocation(
                        8L, new UpdateInventoryLocationRequest("ZA-R04-S02-B12", 4L, "relocate")));

        assertEquals("ZONE_CAPACITY_EXCEEDED", capacity.getCode());
        verify(inventoryRepository, never()).save(inventory);
    }

    @Test
    void locationUpdatePersistsValidRelocationAndRecordsMovement() {
        Inventory inventory = inventory(8L, 3L, "ZA-R01-S01-B01");
        inventory.setQuantity(new BigDecimal("2"));
        when(inventoryRepository.findById(8L)).thenReturn(Optional.of(inventory));
        when(jdbc.queryForList(
                        org.mockito.ArgumentMatchers.contains("SELECT id,zone_code,status,capacity_m3"),
                        org.mockito.ArgumentMatchers.eq(4L)))
                .thenReturn(List.of(Map.of(
                        "id", 4L, "zone_code", "A", "status", "ACTIVE",
                        "capacity_m3", new BigDecimal("100"))));
        when(jdbc.queryForObject(
                        org.mockito.ArgumentMatchers.contains("warehouse_locations"),
                        org.mockito.ArgumentMatchers.eq(Integer.class),
                        org.mockito.ArgumentMatchers.eq("ZA-R04-S02-B12"),
                        org.mockito.ArgumentMatchers.eq(4L)))
                .thenReturn(1);
        when(jdbc.queryForObject(
                        org.mockito.ArgumentMatchers.contains("SELECT quantity*COALESCE"),
                        org.mockito.ArgumentMatchers.eq(BigDecimal.class),
                        org.mockito.ArgumentMatchers.eq(8L)))
                .thenReturn(new BigDecimal("2"));
        when(jdbc.queryForObject(
                        org.mockito.ArgumentMatchers.contains("SELECT COALESCE(SUM"),
                        org.mockito.ArgumentMatchers.eq(BigDecimal.class),
                        org.mockito.ArgumentMatchers.eq(4L)))
                .thenReturn(new BigDecimal("3"));
        InventoryProjection projection = mock(InventoryProjection.class);
        when(projection.getStockStatus()).thenReturn("SAFE");
        when(inventoryRepository.findInventoryViewById(8L)).thenReturn(Optional.of(projection));

        service.updateLocation(8L, new UpdateInventoryLocationRequest("za-r04-s02-b12", 4L, "relocate"));

        assertEquals(4L, inventory.getZoneId());
        assertEquals("ZA-R04-S02-B12", inventory.getLocationCode());
        verify(inventoryRepository).save(inventory);
        verify(movementRecorder).record(
                5L, 10L, 8L, "RELOCATE", BigDecimal.ZERO, new BigDecimal("2"), new BigDecimal("2"),
                "ZA-R01-S01-B01", "ZA-R04-S02-B12", "INVENTORY", 8L, null, "relocate");
    }

    private Inventory inventory(Long id, Long zoneId, String locationCode) {
        Inventory inventory = new Inventory();
        ReflectionTestUtils.setField(inventory, "id", id);
        inventory.setCustomerId(5L);
        inventory.setProductId(10L);
        inventory.setQuantity(BigDecimal.ONE);
        inventory.setAllocatedQuantity(BigDecimal.ZERO);
        inventory.setZoneId(zoneId);
        inventory.setLocationCode(locationCode);
        return inventory;
    }
}
