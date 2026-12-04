package com.warehouse.product.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.ProductCategory;
import com.warehouse.common.enums.ProductStatus;
import com.warehouse.common.enums.StockStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.product.dto.ProductRequest;
import com.warehouse.product.dto.UpdateProductStatusRequest;
import com.warehouse.product.model.Product;
import com.warehouse.product.repository.ProductProjection;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

class ProductServiceImplTest {
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ProductServiceImpl service =
            new ProductServiceImpl(productRepository, customerRepository, userRepository);

    @Test
    void customerCreateCalculatesVolumeAndSetsProductActive() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(2L, "SKU-1")).thenReturn(false);
        when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ProductProjection projection = productProjection();
        when(productRepository.findProductViewById(null)).thenReturn(Optional.of(projection));

        service.create("owner@example.com", UserRole.CUSTOMER.name(), new ProductRequest(
                null,
                " SKU-1 ",
                null,
                " Product ",
                ProductCategory.OTHER,
                null,
                " thùng ",
                new BigDecimal("100"),
                new BigDecimal("50"),
                new BigDecimal("20")));

        var captor = org.mockito.ArgumentCaptor.forClass(Product.class);
        verify(productRepository).saveAndFlush(captor.capture());
        Product saved = captor.getValue();
        assertEquals("SKU-1", saved.getSku());
        assertEquals("Product", saved.getName());
        assertEquals(new BigDecimal("0.100000"), saved.getVolumeM3());
        assertEquals(ProductStatus.ACTIVE, saved.getStatus());
    }

    @Test
    void rejectsDuplicateSkuWithinCustomer() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(2L, "SKU-1")).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(
                        "owner@example.com",
                        UserRole.CUSTOMER.name(),
                        productRequest(
                                "SKU-1",
                                new BigDecimal("10"),
                                new BigDecimal("10"),
                                new BigDecimal("10"))));

        assertEquals("PRODUCT_SKU_ALREADY_EXISTS", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void rejectsPartialDimensionsBeforeWritingProduct() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(2L, "SKU-1")).thenReturn(false);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(
                        "owner@example.com",
                        UserRole.CUSTOMER.name(),
                        productRequest("SKU-1", new BigDecimal("10"), null, null)));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void customerProductSearchIgnoresRequestedOtherCustomerId() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(productRepository.searchProducts(
                        2L,
                        null,
                        null,
                        null,
                        null,
                        PageRequest.of(0, 10)))
                .thenReturn(Page.empty());

        service.getProducts(
                "owner@example.com",
                UserRole.CUSTOMER.name(),
                null,
                999L,
                null,
                null,
                null,
                PageRequest.of(0, 10));

        verify(productRepository).searchProducts(
                2L, null, null, null, null, PageRequest.of(0, 10));
    }

    @Test
    void customerCannotReadAnotherCustomersProduct() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        ProductProjection product = mock(ProductProjection.class);
        when(product.getCustomerId()).thenReturn(999L);
        when(productRepository.findProductViewById(13L)).thenReturn(Optional.of(product));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.getById(13L, "owner@example.com", UserRole.CUSTOMER.name()));

        assertEquals("PRODUCT_ACCESS_DENIED", exception.getCode());
        verify(productRepository).findProductViewById(13L);
    }

    @Test
    void hidingProductWithBusinessReferencesIsRejected() {
        Product product = mock(Product.class);
        when(product.getId()).thenReturn(12L);
        when(product.getCustomerId()).thenReturn(2L);
        when(product.getStatus()).thenReturn(ProductStatus.ACTIVE);
        when(productRepository.findById(12L)).thenReturn(Optional.of(product));
        when(productRepository.countActiveOperations(12L)).thenReturn(1L);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.updateStatus(
                        12L,
                        "admin@example.com",
                        UserRole.ADMIN.name(),
                        new UpdateProductStatusRequest(ProductStatus.HIDDEN)));

        assertEquals("PRODUCT_IN_ACTIVE_OPERATION", exception.getCode());
        verify(productRepository, never()).saveAndFlush(any(Product.class));
    }

    @Test
    void mapsOnlyProductSkuConstraintViolationToSkuConflict() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(2L, "SKU-1")).thenReturn(false);
        when(productRepository.saveAndFlush(any(Product.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate product SKU",
                        new SQLException("Duplicate entry for key 'products.products_index_0'", "23000", 1062)));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(
                        "owner@example.com",
                        UserRole.CUSTOMER.name(),
                        productRequest(
                                "SKU-1",
                                new BigDecimal("10"),
                                new BigDecimal("10"),
                                new BigDecimal("10"))));

        assertEquals("PRODUCT_SKU_ALREADY_EXISTS", exception.getCode());
    }

    @Test
        void preservesUnrelatedDatabaseIntegrityViolations() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(productRepository.existsByCustomerIdAndSkuIgnoreCase(2L, "SKU-1")).thenReturn(false);
        DataIntegrityViolationException databaseException = new DataIntegrityViolationException(
                "unrelated constraint",
                new SQLException("Duplicate entry for key 'invoices.PRIMARY'", "23000", 1062));
        when(productRepository.saveAndFlush(any(Product.class))).thenThrow(databaseException);

        DataIntegrityViolationException exception = assertThrows(
                DataIntegrityViolationException.class,
                () -> service.create(
                        "owner@example.com",
                        UserRole.CUSTOMER.name(),
                        productRequest(
                                "SKU-1",
                                new BigDecimal("10"),
                                new BigDecimal("10"),
                                new BigDecimal("10"))));

        assertSame(databaseException, exception);
    }

    private ProductRequest productRequest(String sku, BigDecimal length, BigDecimal width, BigDecimal height) {
        return new ProductRequest(
                null, sku, null, "Product", null, null, "thùng", length, width, height);
    }

    @Test
    void generatesDistinctSkusOnServerWhenCustomerOmitsSku() {
        User user = new User();
        user.setId(5L);
        Customer customer = mock(Customer.class);
        when(customer.getId()).thenReturn(2L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.findByUserId(5L)).thenReturn(Optional.of(customer));
        java.util.List<String> skus = new java.util.ArrayList<>();
        when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(invocation -> {
            Product product = invocation.getArgument(0);
            skus.add(product.getSku());
            return product;
        });
        ProductProjection generatedProjection = productProjection();
        when(productRepository.findProductViewById(null)).thenReturn(Optional.of(generatedProjection));
        service.create("owner@example.com", "CUSTOMER", productRequest(null, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN));
        service.create("owner@example.com", "CUSTOMER", productRequest("  ", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN));
        org.assertj.core.api.Assertions.assertThat(skus).hasSize(2).doesNotHaveDuplicates()
                .allMatch(sku -> sku.matches("SKU-2-[A-F0-9]{32}"));
    }

    @Test
    void generatesSkuForAdminAndRejectsServiceUnitsBeforeWriting() {
        when(customerRepository.existsById(2L)).thenReturn(true);
        when(productRepository.saveAndFlush(any(Product.class))).thenAnswer(invocation -> invocation.getArgument(0));
        ProductProjection generatedProjection = productProjection();
        when(productRepository.findProductViewById(null)).thenReturn(Optional.of(generatedProjection));
        service.create("admin@example.com", "ADMIN", new ProductRequest(2L, null, null, "Product", null, null,
                "hộp", BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN));
        var captor = org.mockito.ArgumentCaptor.forClass(Product.class);
        verify(productRepository).saveAndFlush(captor.capture());
        org.assertj.core.api.Assertions.assertThat(captor.getValue().getSku()).matches("SKU-2-[A-F0-9]{32}");
        for (String unit : java.util.List.of("m3", "m³", "chuyến", "kỳ", "bộ", "Bộ", "pallet", "PALLET")) {
            BusinessException error = assertThrows(BusinessException.class, () -> service.create("admin@example.com", "ADMIN",
                    new ProductRequest(2L, null, null, "Product", null, null, unit, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.TEN)));
            assertEquals("INVALID_PRODUCT_UNIT", error.getCode());
        }
        verify(productRepository, org.mockito.Mockito.times(1)).saveAndFlush(any(Product.class));
    }

    private ProductProjection productProjection() {
        ProductProjection projection = mock(ProductProjection.class);
        when(projection.getStatus()).thenReturn(ProductStatus.ACTIVE.name());
        when(projection.getStockStatus()).thenReturn(StockStatus.SAFE.name());
        return projection;
    }
}
