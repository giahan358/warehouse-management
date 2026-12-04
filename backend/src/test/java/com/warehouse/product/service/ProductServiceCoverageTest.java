package com.warehouse.product.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.ProductCategory;
import com.warehouse.common.enums.ProductStatus;
import com.warehouse.common.enums.StockStatus;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.product.dto.UpdateProductRequest;
import com.warehouse.product.dto.ProductRequest;
import com.warehouse.product.dto.UpdateProductStatusRequest;
import com.warehouse.product.model.Product;
import com.warehouse.product.repository.ProductProjection;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

class ProductServiceCoverageTest {
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ProductServiceImpl service =
            new ProductServiceImpl(productRepository, customerRepository, userRepository, jdbc);

    @Test
    void customerProductSearchUsesOwnProfileAndValidatesRolePageAndFilters() {
        var pageable = PageRequest.of(0, 10);
        var user = new com.warehouse.user.model.User();
        user.setId(7L);
        Customer customer = customerWithCapacity("100");
        ReflectionTestUtils.setField(customer, "id", 6L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(customer));
        when(productRepository.searchProducts(eq(6L), eq("chair"), any(), any(), any(), eq(pageable)))
                .thenReturn(Page.empty(pageable));

        assertEquals(0, service.getProducts(
                "owner@example.com", UserRole.CUSTOMER.name(), " chair ", null,
                "OTHER", "ACTIVE", "SAFE", pageable).totalElements());
        assertThrows(
                BusinessException.class,
                () -> service.getProducts("admin@example.com", null, null, null, null, null, null, pageable));
        assertThrows(
                BusinessException.class,
                () -> service.getProducts("admin@example.com", UserRole.ADMIN.name(), null, null, null, null, null,
                        PageRequest.of(0, 101)));
        assertThrows(
                BusinessException.class,
                () -> service.getProducts("admin@example.com", UserRole.ADMIN.name(), null, null, "unknown", null,
                        null, pageable));
    }

    @Test
    void customerProductSearchRejectsMissingAccountAndProfile() {
        when(userRepository.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        BusinessException missingUser = assertThrows(
                BusinessException.class,
                () -> service.getProducts(
                        "missing@example.com", UserRole.CUSTOMER.name(), null, null, null, null, null,
                        PageRequest.of(0, 10)));
        assertEquals("UNAUTHENTICATED", missingUser.getCode());

        var user = new com.warehouse.user.model.User();
        user.setId(7L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.empty());
        BusinessException missingProfile = assertThrows(
                BusinessException.class,
                () -> service.getProducts(
                        "owner@example.com", UserRole.CUSTOMER.name(), null, null, null, null, null,
                        PageRequest.of(0, 10)));
        assertEquals("CUSTOMER_PROFILE_NOT_FOUND", missingProfile.getCode());
    }

    @Test
    void customerCanReadOnlyOwnProduct() {
        ProductProjection product = responseProjection();
        when(product.getCustomerId()).thenReturn(2L);
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(product));
        var user = new com.warehouse.user.model.User();
        user.setId(7L);
        Customer own = customerWithCapacity("100");
        ReflectionTestUtils.setField(own, "id", 2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(own));

        service.getById(12L, "owner@example.com", UserRole.CUSTOMER.name());

        Customer otherCustomer = customerWithCapacity("100");
        ReflectionTestUtils.setField(otherCustomer, "id", 3L);
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(otherCustomer));
        BusinessException forbidden = assertThrows(
                BusinessException.class,
                () -> service.getById(12L, "owner@example.com", UserRole.CUSTOMER.name()));
        assertEquals("PRODUCT_ACCESS_DENIED", forbidden.getCode());
        assertThrows(
                BusinessException.class,
                () -> service.getById(99L, "admin@example.com", UserRole.ADMIN.name()));
    }

    @Test
    void customerCreateRejectsDuplicateSkuAndPartialDimensions() {
        var user = new com.warehouse.user.model.User();
        user.setId(7L);
        Customer customer = customerWithCapacity("100");
        ReflectionTestUtils.setField(customer, "id", 6L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(customer));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(6L, "SKU-NEW")).thenReturn(true, false);

        BusinessException duplicate = assertThrows(
                BusinessException.class,
                () -> service.create("owner@example.com", UserRole.CUSTOMER.name(), createRequest(null)));
        assertEquals("PRODUCT_SKU_ALREADY_EXISTS", duplicate.getCode());
        BusinessException partialDimensions = assertThrows(
                BusinessException.class,
                () -> service.create(
                        "owner@example.com", UserRole.CUSTOMER.name(),
                        new ProductRequest(null, "SKU-NEW", null, "Product", ProductCategory.OTHER, null,
                                "thùng", BigDecimal.TEN, null, BigDecimal.TEN)));
        assertEquals("VALIDATION_ERROR", partialDimensions.getCode());
    }

    @Test
    void hiddenProductWithActiveOperationsCannotBeHiddenButOtherStatusTransitionsWork() {
        Product product = existingProduct();
        when(productRepository.findById(12L)).thenReturn(Optional.of(product));
        when(productRepository.countActiveOperations(12L)).thenReturn(1L);

        BusinessException conflict = assertThrows(
                BusinessException.class,
                () -> service.updateStatus(
                        12L, "admin@example.com", UserRole.ADMIN.name(),
                        new UpdateProductStatusRequest(ProductStatus.HIDDEN)));
        assertEquals("PRODUCT_IN_ACTIVE_OPERATION", conflict.getCode());

        product.setStatus(ProductStatus.HIDDEN);
        when(productRepository.saveAndFlush(product)).thenReturn(product);
        ProductProjection hiddenProjection = responseProjection();
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(hiddenProjection));
        service.updateStatus(
                12L, "admin@example.com", UserRole.ADMIN.name(),
                new UpdateProductStatusRequest(ProductStatus.ACTIVE));

        verify(productRepository).saveAndFlush(product);
    }

    @Test
    void createMapsConcurrentSkuConstraintAndRethrowsOtherDatabaseFailures() {
        when(customerRepository.existsById(6L)).thenReturn(true);
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(6L, "SKU-NEW")).thenReturn(false);
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(
                new org.springframework.dao.DataIntegrityViolationException(
                        "duplicate",
                        new java.sql.SQLException("Duplicate entry for key 'products_index_0'", "23000", 1062)));

        BusinessException duplicate = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", UserRole.ADMIN.name(), createRequest(6L)));

        assertEquals("PRODUCT_SKU_ALREADY_EXISTS", duplicate.getCode());
    }

    @Test
    void updateRecalculatesVolumeAndPersistsExtendedProductFields() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        Product product = existingProduct();
        Customer customer = customerWithCapacity("100");
        mockUpdateLookups(current, product, customer, 2L);
        ProductProjection updated = responseProjection();
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current), Optional.of(updated));

        var response = service.update(12L, "admin@example.com", UserRole.ADMIN.name(), updateRequest(
                new BigDecimal("20"), new BigDecimal("10"), new BigDecimal("10"),
                new BigDecimal("2"), new BigDecimal("5")));

        assertEquals(new BigDecimal("0.002000"), product.getVolumeM3());
        assertEquals("SKU-NEW", product.getSku());
        assertEquals(Boolean.TRUE, response.trackExpiry());
        assertEquals((short) 30, response.expiryWarningDays());
        verify(productRepository).saveAndFlush(product);
    }

    @Test
    void dimensionsCannotChangeDuringActiveOperationsEvenWhenVolumeIsUnchanged() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        Product product = existingProduct();
        product.setLengthCm(BigDecimal.TEN);
        product.setWidthCm(BigDecimal.TEN);
        product.setHeightCm(BigDecimal.TEN);
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current));
        when(customerRepository.findLockedById(2L)).thenReturn(Optional.of(customerWithCapacity("100")));
        when(productRepository.findLockedById(12L)).thenReturn(Optional.of(product));
        when(productRepository.countActiveOperations(12L)).thenReturn(1L);
        var error = assertThrows(BusinessException.class, () -> service.update(12L, "admin@example.com", "ADMIN",
                updateRequest(new BigDecimal("20"), new BigDecimal("5"), BigDecimal.TEN, null, null)));
        assertEquals("PRODUCT_DIMENSIONS_LOCKED", error.getCode());
        verify(productRepository, never()).saveAndFlush(any());
    }

    @Test
    void unchangedDimensionsStillAllowOtherProductEditsWithStock() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        Product product = existingProduct();
        product.setLengthCm(BigDecimal.TEN);
        product.setWidthCm(BigDecimal.TEN);
        product.setHeightCm(BigDecimal.TEN);
        mockUpdateLookups(current, product, customerWithCapacity("100"), 5L);
        ProductProjection updated = responseProjection();
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current), Optional.of(updated));
        service.update(12L,"admin@example.com","ADMIN",updateRequest(new BigDecimal("10.00"),BigDecimal.TEN,BigDecimal.TEN,null,null));
        verify(productRepository, never()).countActiveOperations(12L);
        verify(productRepository).saveAndFlush(product);
    }

    @Test
    void updateRejectsVolumeChangeThatExceedsCustomerCapacity() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        Product product = existingProduct();
        Customer customer = customerWithCapacity("2");
        mockUpdateLookups(current, product, customer, 10L);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        updateRequest(new BigDecimal("100"), new BigDecimal("100"), new BigDecimal("100"),
                                null, null)));

        assertEquals("CAPACITY_EXCEEDED", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void updateRejectsInconsistentStockThresholdsBeforeWriting() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        Product product = existingProduct();
        Customer customer = customerWithCapacity("100");
        mockUpdateLookups(current, product, customer, 0L);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        updateRequest(new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                                new BigDecimal("10"), new BigDecimal("5"))));

        assertEquals("INVALID_STOCK_THRESHOLDS", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void warehouseStaffCannotUpdateProducts() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "staff@example.com",
                        UserRole.WAREHOUSE_STAFF.name(),
                        updateRequest(new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                                null, null)));

        assertEquals("FORBIDDEN", exception.getCode());
        verify(productRepository, never()).findLockedById(12L);
    }

    @Test
    void adminCreateRequiresAnExistingCustomer() {
        BusinessException missingId = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", UserRole.ADMIN.name(), createRequest(null)));
        when(customerRepository.existsById(99L)).thenReturn(false);
        BusinessException unknownCustomer = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", UserRole.ADMIN.name(), createRequest(99L)));

        assertEquals("VALIDATION_ERROR", missingId.getCode());
        assertEquals("CUSTOMER_NOT_FOUND", unknownCustomer.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void adminCreateSetsOwnerAndReturnsSavedProduct() {
        when(customerRepository.existsById(6L)).thenReturn(true);
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(6L, "SKU-NEW")).thenReturn(false);
        when(productRepository.saveAndFlush(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        ProductProjection projection = responseProjection();
        when(productRepository.findProductViewById(null)).thenReturn(Optional.of(projection));

        service.create("admin@example.com", UserRole.ADMIN.name(), createRequest(6L));

        var captor = org.mockito.ArgumentCaptor.forClass(Product.class);
        verify(productRepository).saveAndFlush(captor.capture());
        assertEquals(6L, captor.getValue().getCustomerId());
        assertEquals(ProductStatus.ACTIVE, captor.getValue().getStatus());
    }

    @Test
    void updateRejectsExpiryTrackingWithoutWarningPeriod() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        mockUpdateLookups(current, existingProduct(), customerWithCapacity("100"), 0L);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        updateRequest(new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                                null, null, null, null)));

        assertEquals("INVALID_EXPIRY_WARNING", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void updateRejectsInactivePreferredZoneBeforeWritingProduct() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        mockUpdateLookups(current, existingProduct(), customerWithCapacity("100"), 0L);
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(99L))).thenReturn(0);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        updateRequest(new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                                null, null, 99L, (short) 30)));

        assertEquals("INVALID_PREFERRED_ZONE", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void updateChecksConfiguredZoneCategoryAndReturnsMappedExtendedProduct() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        Product product = existingProduct();
        mockUpdateLookups(current, product, customerWithCapacity("100"), 0L);
        ProductProjection updated = responseProjection();
        when(updated.getCategory()).thenReturn(ProductCategory.OTHER.name());
        when(updated.getOnHand()).thenReturn(BigDecimal.TEN);
        when(updated.getAllocated()).thenReturn(BigDecimal.ONE);
        when(updated.getAvailable()).thenReturn(new BigDecimal("9"));
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current), Optional.of(updated));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(99L))).thenReturn(1, 1);
        when(jdbc.queryForObject(
                        anyString(), eq(Integer.class), eq(99L), eq(ProductCategory.OTHER.name())))
                .thenReturn(1);

        var response = service.update(
                12L,
                "admin@example.com",
                UserRole.ADMIN.name(),
                updateRequest(
                        new BigDecimal("20"),
                        new BigDecimal("10"),
                        new BigDecimal("10"),
                        null,
                        null,
                        99L,
                        (short) 30));

        assertEquals(ProductCategory.OTHER, response.category());
        assertEquals(new BigDecimal("0.002000"), product.getVolumeM3());
        assertEquals(99L, product.getPreferredZoneId());
        assertEquals(new BigDecimal("10"), response.onHand());
        assertEquals(new BigDecimal("9"), response.available());
    }

    @Test
    void updateReportsMissingLockedCustomerOrProduct() {
        ProductProjection current = mock(ProductProjection.class);
        when(current.getCustomerId()).thenReturn(2L);
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current));
        when(customerRepository.findLockedById(2L)).thenReturn(Optional.empty());

        BusinessException missingCustomer = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        updateRequest(new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                                null, null)));
        assertEquals("CUSTOMER_NOT_FOUND", missingCustomer.getCode());

        when(customerRepository.findLockedById(2L))
                .thenReturn(Optional.of(customerWithCapacity("100")));
        when(productRepository.findLockedById(12L)).thenReturn(Optional.empty());
        BusinessException missingProduct = assertThrows(
                BusinessException.class,
                () -> service.update(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        updateRequest(new BigDecimal("10"), new BigDecimal("10"), new BigDecimal("10"),
                                null, null)));
        assertEquals("PRODUCT_NOT_FOUND", missingProduct.getCode());
    }

    @Test
    void updateStatusReportsMissingProduct() {
        BusinessException missing = assertThrows(
                BusinessException.class,
                () -> service.updateStatus(
                        404L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        new UpdateProductStatusRequest(ProductStatus.ACTIVE)));

        assertEquals("PRODUCT_NOT_FOUND", missing.getCode());
    }

    private void mockUpdateLookups(
            ProductProjection current, Product product, Customer customer, long storedQuantity) {
        when(productRepository.findProductViewById(12L)).thenReturn(Optional.of(current));
        when(customerRepository.findLockedById(2L)).thenReturn(Optional.of(customer));
        when(productRepository.findLockedById(12L)).thenReturn(Optional.of(product));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCaseAndIdNot(2L, "SKU-NEW", 12L))
                .thenReturn(false);
        when(customerRepository.sumStoredQuantityByProduct(2L, 12L))
                .thenReturn(BigDecimal.valueOf(storedQuantity));
        when(customerRepository.sumReservedQuantityByProduct(2L, 12L)).thenReturn(BigDecimal.ZERO);
        when(customerRepository.sumStoredVolume(2L)).thenReturn(BigDecimal.ONE);
        when(customerRepository.sumReservedInboundVolume(2L)).thenReturn(new BigDecimal("0.5"));
        when(productRepository.saveAndFlush(any(Product.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Product existingProduct() {
        Product product = new Product();
        ReflectionTestUtils.setField(product, "id", 12L);
        product.setCustomerId(2L);
        product.setVolumeM3(new BigDecimal("0.001000"));
        return product;
    }

    private Customer customerWithCapacity(String capacity) {
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 2L);
        customer.setCapacityM3(new BigDecimal(capacity));
        return customer;
    }

    private UpdateProductRequest updateRequest(
            BigDecimal length,
            BigDecimal width,
            BigDecimal height,
            BigDecimal minStock,
            BigDecimal maxStock) {
        return updateRequest(length, width, height, minStock, maxStock, null, (short) 30);
    }

    private UpdateProductRequest updateRequest(
            BigDecimal length,
            BigDecimal width,
            BigDecimal height,
            BigDecimal minStock,
            BigDecimal maxStock,
            Long preferredZoneId,
            Short expiryWarningDays) {
        return new UpdateProductRequest(
                "SKU-NEW", " ", " Updated Product ", ProductCategory.OTHER, " ",
                " thùng ", length, width, height, BigDecimal.ONE, 12, (short) 2,
                " Carton ", preferredZoneId, true, expiryWarningDays, true, minStock, maxStock);
    }

    private ProductRequest createRequest(Long customerId) {
        return new ProductRequest(
                customerId,
                "SKU-NEW",
                null,
                "New Product",
                ProductCategory.OTHER,
                null,
                "thùng",
                BigDecimal.TEN,
                BigDecimal.TEN,
                BigDecimal.TEN);
    }

    private ProductProjection responseProjection() {
        ProductProjection projection = mock(ProductProjection.class);
        when(projection.getStatus()).thenReturn(ProductStatus.ACTIVE.name());
        when(projection.getStockStatus()).thenReturn(StockStatus.SAFE.name());
        when(projection.getTrackExpiry()).thenReturn(true);
        when(projection.getExpiryWarningDays()).thenReturn((short) 30);
        return projection;
    }
}
