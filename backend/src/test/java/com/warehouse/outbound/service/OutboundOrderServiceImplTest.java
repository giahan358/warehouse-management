package com.warehouse.outbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.enums.Carrier;
import com.warehouse.common.enums.CodStatus;
import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.common.enums.OutboundStatus;
import com.warehouse.common.enums.ProductStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inventory.model.Inventory;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.service.InventoryMovementRecorder;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.outbound.dto.CreateOutboundOrderRequest;
import com.warehouse.outbound.dto.OutboundItemRequest;
import com.warehouse.outbound.dto.UpdateOutboundActualQuantityRequest;
import com.warehouse.outbound.dto.UpdateTrackingRequest;
import com.warehouse.outbound.model.OutboundOrder;
import com.warehouse.outbound.model.OutboundOrderItem;
import com.warehouse.outbound.repository.OutboundOrderItemRepository;
import com.warehouse.outbound.repository.OutboundOrderRepository;
import com.warehouse.outbound.repository.OutboundStatusCountProjection;
import com.warehouse.product.model.Product;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class OutboundOrderServiceImplTest {
    @Mock private OutboundOrderRepository orders;
    @Mock private OutboundOrderItemRepository orderItems;
    @Mock private InventoryRepository inventories;
    @Mock private ProductRepository products;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;
    @Mock private InvoiceRepository invoices;
    @Mock private org.springframework.context.ApplicationEventPublisher events;
    @Mock private InventoryMovementRecorder movementRecorder;
    @InjectMocks private OutboundOrderServiceImpl service;

    @Test
    void listsOrdersWithCustomerNamesAndAggregatedItemQuantities() throws Exception {
        OutboundOrder order = order(OutboundStatus.PENDING);
        order.setRecipientName("Receiver");
        order.setRecipientPhone("0900000000");
        order.setDeliveryAddress("Address");
        order.setCreatedAt(LocalDateTime.now());
        OutboundOrderItem first = item(new BigDecimal("2"), null);
        first.setId(1L);
        OutboundOrderItem second = item(new BigDecimal("3"), null);
        second.setId(2L);
        Customer customer = new Customer();
        customer.setBusinessName("Acme");
        setId(customer, 8L);
        when(orders.searchOrders(null, null, null, null, null, "box", PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(order), PageRequest.of(0, 10), 1));
        when(customers.findAllById(List.of(8L))).thenReturn(List.of(customer));
        when(orderItems.findByOrderIdInOrderById(List.of(21L))).thenReturn(List.of(first, second));

        var response = service.getOrders("admin@example.com", "ADMIN", " ", null, null,
                null, null, " box ", PageRequest.of(0, 10));

        assertEquals(1, response.content().size());
        assertEquals("Acme", response.content().getFirst().customerName());
        assertEquals(2, response.content().getFirst().itemCount());
        assertEquals(new BigDecimal("5"), response.content().getFirst().totalQuantity());
    }


    @Test
    void rejectsInvalidOrderSearchArgumentsAndUnknownRole() {
        assertThrows(BusinessException.class, () -> service.getOrders("admin@example.com", "ADMIN",
                "NOT_A_STATUS", null, null, null, null, null, PageRequest.of(0, 10)));
        assertThrows(BusinessException.class, () -> service.getOrders("admin@example.com", "ADMIN",
                null, LocalDate.of(2026, 2, 2), LocalDate.of(2026, 2, 1), null, null, null,
                PageRequest.of(0, 10)));
        assertThrows(BusinessException.class, () -> service.getStatusCounts("admin@example.com", "unknown", null, null));
        assertThrows(BusinessException.class, () -> service.getOrders("admin@example.com", "ADMIN",
                null, null, null, null, null, null, PageRequest.of(0, 101)));
        verify(orders, org.mockito.Mockito.never()).searchOrders(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
    }

    @Test
    void customerCannotReadAnotherCustomersOrderAndMissingOrdersAreNotFound() throws Exception {
        OutboundOrder order = order(OutboundStatus.PENDING);
        when(orders.findById(21L)).thenReturn(Optional.of(order));
        User user = new User();
        user.setId(5L);
        Customer other = new Customer();
        setId(other, 9L);
        other.setUserId(5L);
        when(users.findByEmailIgnoreCase("other@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(other));

        assertThrows(BusinessException.class, () -> service.getById(21L, "other@example.com", "CUSTOMER"));
        assertThrows(com.warehouse.common.exception.ResourceNotFoundException.class,
                () -> service.getById(404L, "admin@example.com", "ADMIN"));
    }

    @Test
    void getByIdMapsProductDetailsAndAllowsStaff() throws Exception {
        OutboundOrder order = order(OutboundStatus.PACKED);
        OutboundOrderItem orderItem = item(BigDecimal.ONE, BigDecimal.ONE);
        Product product = new Product();
        setId(product, 11L);
        product.setSku("SKU-11");
        product.setName("Widget");
        product.setUnit("box");
        when(orders.findById(21L)).thenReturn(Optional.of(order));
        when(customers.findById(8L)).thenReturn(Optional.empty());
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(orderItem));
        when(products.findAllById(List.of(11L))).thenReturn(List.of(product));

        var response = service.getById(21L, "staff@example.com", "WAREHOUSE_STAFF");

        assertEquals(OutboundStatus.PACKED, response.status());
        assertEquals(1, response.items().size());
        assertEquals("SKU-11", response.items().getFirst().sku());
        assertEquals(null, response.customerName());
    }

    @Test
    void startPreparingRejectsInventoryThatNoLongerCoversReservation() {
        OutboundOrder order = order(OutboundStatus.PENDING);
        OutboundOrderItem orderItem = item(new BigDecimal("3"), null);
        Inventory inventory = inventory(new BigDecimal("2"), new BigDecimal("3"));
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(orderItem));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.startPreparing(21L));

        assertEquals("INSUFFICIENT_STOCK", exception.getCode());
        verify(inventories, org.mockito.Mockito.never()).save(inventory);
    }

    @Test
    void updatingActualQuantityWithoutChangeDoesNotRecordMovementAndRejectsUnknownItem() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        OutboundOrderItem orderItem = item(BigDecimal.TEN, new BigDecimal("8"));
        Inventory inventory = inventory(new BigDecimal("92"), BigDecimal.ZERO);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(orderItem));
        when(customers.findLockedById(8L)).thenReturn(Optional.of(new Customer()));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(customers.findById(8L)).thenReturn(Optional.empty());
        when(products.findAllById(List.of(11L))).thenReturn(List.of());

        service.updateActualQuantity(21L, 31L, new UpdateOutboundActualQuantityRequest(new BigDecimal("8"), "  "));

        assertEquals(new BigDecimal("92"), inventory.getQuantity());
        assertEquals(null, orderItem.getPickNote());
        verify(movementRecorder, org.mockito.Mockito.never()).record(org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        assertThrows(com.warehouse.common.exception.ResourceNotFoundException.class,
                () -> service.updateActualQuantity(21L, 404L,
                        new UpdateOutboundActualQuantityRequest(BigDecimal.ONE, null)));
    }

    @Test
    void createRejectsMissingAddressPaymentAndInconsistentCodAmounts() throws Exception {
        stubCustomerIdentity();

        CreateOutboundOrderRequest missingAddress = new CreateOutboundOrderRequest("Receiver", "0900000000", " ",
                PaymentMethod.NO_COLLECTION, Carrier.GHN, null, null, List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));
        CreateOutboundOrderRequest legacyVnpay = new CreateOutboundOrderRequest("Receiver", "0900000000", "Address",
                PaymentMethod.VNPAY, Carrier.GHN, BigDecimal.ZERO, null, List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));
        CreateOutboundOrderRequest missingPayment = new CreateOutboundOrderRequest("Receiver", "0900000000", "Address",
                null, Carrier.GHN, null, null, List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));
        CreateOutboundOrderRequest vnpayWithCodAmount = new CreateOutboundOrderRequest("Receiver", "0900000000", "Address",
                PaymentMethod.NO_COLLECTION, Carrier.GHN, BigDecimal.ONE, null, List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));
        CreateOutboundOrderRequest negativeCod = new CreateOutboundOrderRequest("Receiver", "0900000000", "Address",
                PaymentMethod.COD, Carrier.GHN, BigDecimal.ONE.negate(), null,
                List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));

        assertThrows(BusinessException.class, () -> service.create("owner@example.com", missingAddress));
        assertThrows(BusinessException.class, () -> service.create("owner@example.com", missingPayment));
        assertThrows(BusinessException.class, () -> service.create("owner@example.com", legacyVnpay));
        assertThrows(BusinessException.class, () -> service.create("owner@example.com", vnpayWithCodAmount));
        assertThrows(BusinessException.class, () -> service.create("owner@example.com", negativeCod));
        verify(orders, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void selfPickupCanBeCreatedWithoutAddressOrPayment() throws Exception {
        stubCustomerIdentity();
        Product product = new Product();
        setId(product, 11L);
        product.setCustomerId(8L);
        product.setSku("SKU-11");
        product.setName("Widget");
        product.setUnit("box");
        Inventory stock = inventory(new BigDecimal("5"), BigDecimal.ZERO);
        when(products.findById(11L)).thenReturn(Optional.of(product));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(stock));
        when(orders.save(any())).thenAnswer(invocation -> {
            OutboundOrder saved = invocation.getArgument(0);
            saved.setId(21L);
            return saved;
        });
        when(products.findAllById(any())).thenReturn(List.of(product));
        when(orderItems.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CreateOutboundOrderRequest request = new CreateOutboundOrderRequest(" Receiver ", " 0900000000 ", null,
                null, Carrier.SELF_PICKUP, null, " note ", List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));

        var created = service.create("owner@example.com", request);

        assertEquals(PaymentMethod.NO_COLLECTION, created.paymentMethod());
        assertEquals(OutboundStatus.PENDING, created.status());
        assertEquals(null, created.deliveryAddress());
    }


    @Test
    void startPreparingRejectsInsufficientAllocationAndMarkPackedRejectsEmptyOrder() {
        OutboundOrder pending = order(OutboundStatus.PENDING);
        Inventory stock = inventory(new BigDecimal("5"), BigDecimal.ONE);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(pending));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item(new BigDecimal("2"), null)));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(stock));

        assertThrows(BusinessException.class, () -> service.startPreparing(21L));

        OutboundOrder preparing = order(OutboundStatus.PREPARING);
        when(orders.findLockedById(22L)).thenReturn(Optional.of(preparing));
        when(orderItems.findByOrderIdOrderById(22L)).thenReturn(List.of());
        assertThrows(BusinessException.class, () -> service.markPacked(22L));
    }

    @Test
    void returnedOrderUsesRequestedQuantityWhenActualIsNullAndDoesNotRestockZero() {
        OutboundOrder order = order(OutboundStatus.IN_DELIVERY);
        order.setCodAmount(new BigDecimal("250.00"));
        OutboundOrderItem unknownActual = item(new BigDecimal("3"), null);
        unknownActual.setId(31L);
        OutboundOrderItem zeroActual = item(new BigDecimal("4"), BigDecimal.ZERO);
        zeroActual.setId(32L);
        Inventory stock = inventory(new BigDecimal("10"), BigDecimal.ZERO);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(unknownActual, zeroActual));
        when(customers.findLockedById(8L)).thenReturn(Optional.of(new Customer()));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(stock));
        when(customers.findById(8L)).thenReturn(Optional.empty());
        when(products.findAllById(any())).thenReturn(List.of());
        when(orders.save(order)).thenReturn(order);

        var returned = service.markReturned(21L, "  return  ");

        assertEquals(new BigDecimal("13"), stock.getQuantity());
        assertEquals(CodStatus.RETURNED, returned.codStatus());
        assertEquals("return", order.getLastStatusNote());
        verify(inventories, org.mockito.Mockito.times(1)).save(stock);
        verify(movementRecorder, org.mockito.Mockito.times(1)).record(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any());
    }

    @Test
    void nullPreviousActualQuantityIsTreatedAsZeroDuringReconciliation() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        OutboundOrderItem orderItem = item(BigDecimal.TEN, null);
        Inventory stock = inventory(new BigDecimal("20"), BigDecimal.ZERO);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(orderItem));
        when(customers.findLockedById(8L)).thenReturn(Optional.of(new Customer()));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(stock));
        when(customers.findById(8L)).thenReturn(Optional.empty());
        when(products.findAllById(any())).thenReturn(List.of());

        service.updateActualQuantity(21L, 31L, new UpdateOutboundActualQuantityRequest(BigDecimal.ZERO, " "));

        assertEquals(new BigDecimal("20"), stock.getQuantity());
        assertEquals(BigDecimal.ZERO, orderItem.getQuantityActual());
        assertEquals(null, orderItem.getPickNote());
        verify(movementRecorder, org.mockito.Mockito.never()).record(any(), any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any());
    }

    @Test
    void cancellationRejectsUnknownRoleAndNonPendingOrder() {
        OutboundOrder order = order(OutboundStatus.PENDING);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));

        BusinessException forbidden = assertThrows(BusinessException.class,
                () -> service.cancel(21L, "user@example.com", "INVENTORY", "reason"));
        assertEquals("FORBIDDEN", forbidden.getCode());

        order.setStatus(OutboundStatus.PREPARING);
        BusinessException invalidStatus = assertThrows(BusinessException.class,
                () -> service.cancel(21L, "admin@example.com", "ADMIN", "reason"));
        assertEquals("INVALID_ORDER_STATUS", invalidStatus.getCode());
        verify(inventories, org.mockito.Mockito.never()).save(any());
    }

    private OutboundStatusCountProjection statusCount(OutboundStatus status, Long count) {
        OutboundStatusCountProjection row = org.mockito.Mockito.mock(OutboundStatusCountProjection.class);
        when(row.getStatus()).thenReturn(status);
        when(row.getCount()).thenReturn(count);
        return row;
    }

    @Test
    void rejectsRequestedQuantityAboveAvailableStock() throws Exception {
        User user = new User();
        user.setId(5L);
        Customer customer = new Customer();
        setId(customer, 8L);
        customer.setUserId(5L);
        Product product = new Product();
        setId(product, 11L);
        product.setCustomerId(8L);
        product.setSku("SKU-11");
        Inventory inventory = new Inventory();
        inventory.setCustomerId(8L);
        inventory.setProductId(11L);
        inventory.setQuantity(new BigDecimal("5"));
        inventory.setAllocatedQuantity(new BigDecimal("2"));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(products.findById(11L)).thenReturn(Optional.of(product));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(orders.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CreateOutboundOrderRequest request = new CreateOutboundOrderRequest("Receiver", "0900000000", "Address",
                PaymentMethod.NO_COLLECTION, null, null, null,
                List.of(new OutboundItemRequest(11L, new BigDecimal("4"))));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create("owner@example.com", request));

        assertEquals("INSUFFICIENT_STOCK", exception.getCode());
        assertEquals(new BigDecimal("2"), inventory.getAllocatedQuantity());
        verify(inventories, org.mockito.Mockito.never()).save(inventory);
    }

    @Test
    void overdueDebtBlocksNewOutboundOrder() throws Exception {
        stubCustomerIdentity();
        when(invoices.existsByCustomerIdAndStatus(8L, InvoiceStatus.OVERDUE)).thenReturn(true);

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create("owner@example.com", validRequest(null, PaymentMethod.NO_COLLECTION, null)));

        assertEquals("OVERDUE_DEBT", exception.getCode());
        verify(orders, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void rejectsLegacyGhtkCarrierForNewOutboundOrder() throws Exception {
        stubCustomerIdentity();

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create("owner@example.com", validRequest(Carrier.GHTK, PaymentMethod.NO_COLLECTION, null)));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        verify(orders, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void codOutboundOrderRequiresPositiveCodAmount() throws Exception {
        stubCustomerIdentity();

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.create("owner@example.com", validRequest(null, PaymentMethod.COD, BigDecimal.ZERO)));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        verify(orders, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void creatingOrderReservesRequestedQuantityWithoutReducingOnHandStock() throws Exception {
        User user = new User();
        user.setId(5L);
        Customer customer = new Customer();
        setId(customer, 8L);
        customer.setUserId(5L);
        customer.setBusinessName("Acme");
        Product product = new Product();
        setId(product, 11L);
        product.setCustomerId(8L);
        product.setSku("SKU-11");
        product.setName("Widget");
        product.setUnit("box");
        Inventory inventory = inventory(new BigDecimal("5"), new BigDecimal("2"));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(products.findById(11L)).thenReturn(Optional.of(product));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(orders.save(any())).thenAnswer(invocation -> {
            OutboundOrder savedOrder = invocation.getArgument(0);
            savedOrder.setId(21L);
            return savedOrder;
        });
        when(products.findAllById(any())).thenReturn(List.of(product));
        when(orderItems.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        CreateOutboundOrderRequest request = new CreateOutboundOrderRequest("Receiver", "0900000000", "Address",
                PaymentMethod.NO_COLLECTION, null, null, null,
                List.of(new OutboundItemRequest(11L, new BigDecimal("3"))));

        var response = service.create("owner@example.com", request);

        assertEquals(OutboundStatus.PENDING, response.status());
        assertEquals(new BigDecimal("5"), inventory.getQuantity());
        assertEquals(new BigDecimal("5"), inventory.getAllocatedQuantity());
        assertEquals("Acme", response.customerName());
        verify(inventories).save(inventory);
        verify(orderItems).saveAll(any());
    }

    @Test
    void returnedOrderRestocksActualPickedQuantityOnlyOnce() {
        OutboundOrder order = order(OutboundStatus.IN_DELIVERY);
        OutboundOrderItem item = item(new BigDecimal("8"), new BigDecimal("7"));
        Inventory inventory = inventory(new BigDecimal("92"), BigDecimal.ZERO);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item));
        when(customers.findLockedById(8L)).thenReturn(Optional.of(new Customer()));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(customers.findById(8L)).thenReturn(Optional.of(new Customer()));
        when(products.findAllById(any())).thenReturn(List.of());
        when(orders.save(order)).thenReturn(order);

        service.markReturned(21L, "Return");

        assertEquals(new BigDecimal("99"), inventory.getQuantity());
        assertEquals(OutboundStatus.RETURNED, order.getStatus());
        assertEquals(CodStatus.NONE, order.getCodStatus());
        assertThrows(BusinessException.class, () -> service.markReturned(21L, "Again"));
        assertEquals(new BigDecimal("99"), inventory.getQuantity());
        verify(inventories, org.mockito.Mockito.times(1)).save(inventory);
    }

    @Test
    void cancellingPendingOrderReleasesReservedStock() {
        OutboundOrder order = order(OutboundStatus.PENDING);
        OutboundOrderItem item = item(new BigDecimal("3"), null);
        Inventory inventory = inventory(new BigDecimal("10"), new BigDecimal("3"));
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(customers.findById(8L)).thenReturn(Optional.of(new Customer()));
        when(products.findAllById(any())).thenReturn(List.of());
        when(orders.save(order)).thenReturn(order);

        service.cancel(21L, "admin@example.com", "ADMIN", "Customer request");

        assertEquals(OutboundStatus.CANCELLED, order.getStatus());
        assertEquals(BigDecimal.ZERO, inventory.getAllocatedQuantity());
        verify(inventories).save(inventory);
    }

    @Test
    void startingPreparationConsumesReservedStockAndSetsInitialPickedQuantity() {
        OutboundOrder order = order(OutboundStatus.PENDING);
        OutboundOrderItem item = item(new BigDecimal("10"), null);
        Inventory inventory = inventory(new BigDecimal("100"), new BigDecimal("10"));
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(customers.findById(8L)).thenReturn(Optional.of(new Customer()));
        when(products.findAllById(any())).thenReturn(List.of());
        when(orders.save(order)).thenReturn(order);

        service.startPreparing(21L);

        assertEquals(new BigDecimal("90"), inventory.getQuantity());
        assertEquals(BigDecimal.ZERO, inventory.getAllocatedQuantity());
        assertEquals(new BigDecimal("10"), item.getQuantityActual());
        assertEquals(OutboundStatus.PREPARING, order.getStatus());
        verify(inventories).save(inventory);
    }

    @Test
    void reducingPickedQuantityRestoresTheDifferenceToOnHandStock() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        OutboundOrderItem item = item(new BigDecimal("10"), new BigDecimal("10"));
        Inventory inventory = inventory(new BigDecimal("90"), BigDecimal.ZERO);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item));
        when(customers.findLockedById(8L)).thenReturn(Optional.of(new Customer()));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));
        when(customers.findById(8L)).thenReturn(Optional.of(new Customer()));
        when(products.findAllById(any())).thenReturn(List.of());

        service.updateActualQuantity(21L, 31L, new UpdateOutboundActualQuantityRequest(new BigDecimal("8"), "damaged"));

        assertEquals(new BigDecimal("92"), inventory.getQuantity());
        assertEquals(new BigDecimal("8"), item.getQuantityActual());
        verify(inventories).save(inventory);
    }

    @Test
    void increasingPickedQuantityIsRejectedWhenRemainingStockIsInsufficient() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        OutboundOrderItem item = item(new BigDecimal("10"), new BigDecimal("8"));
        Inventory inventory = inventory(new BigDecimal("90"), new BigDecimal("89.5"));
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item));
        when(customers.findLockedById(8L)).thenReturn(Optional.of(new Customer()));
        when(inventories.findLockedByCustomerAndProduct(8L, 11L)).thenReturn(List.of(inventory));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.updateActualQuantity(21L, 31L,
                        new UpdateOutboundActualQuantityRequest(new BigDecimal("9"), null)));

        assertEquals("INSUFFICIENT_STOCK", exception.getCode());
        assertEquals(new BigDecimal("90"), inventory.getQuantity());
        assertEquals(new BigDecimal("8"), item.getQuantityActual());
        verify(inventories, org.mockito.Mockito.never()).save(inventory);
    }

    @Test
    void handingOffCodOrderStartsCodReconciliationAndPublishesNotificationEvent() {
        OutboundOrder order = order(OutboundStatus.PACKED);
        order.setPaymentMethod(PaymentMethod.COD);
        order.setCodAmount(new BigDecimal("250.00"));
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of());
        when(customers.findById(8L)).thenReturn(Optional.of(new Customer()));
        when(products.findAllById(any())).thenReturn(List.of());
        when(orders.save(order)).thenReturn(order);

        service.markInDelivery(21L, "staff@example.com");

        assertEquals(OutboundStatus.IN_DELIVERY, order.getStatus());
        assertEquals(CodStatus.PENDING_RECONCILE, order.getCodStatus());
        verify(events).publishEvent(org.mockito.ArgumentMatchers.<Object>argThat(event ->
                event instanceof OutboundInDeliveryEvent deliveryEvent
                        && deliveryEvent.orderId().equals(21L)
                        && deliveryEvent.actorEmail().equals("staff@example.com")));
    }

    @Test
    void trackingCannotBeUpdatedBeforeOrderIsPacked() {
        OutboundOrder order = order(OutboundStatus.PENDING);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));

        assertThrows(BusinessException.class,
                () -> service.updateTracking(21L, new UpdateTrackingRequest(Carrier.GHN, "TRACK-21")));
        verify(orders, org.mockito.Mockito.never()).save(order);
    }

    @Test
    void trackingCanBeUpdatedAfterPackingAndIsTrimmed() {
        OutboundOrder order = order(OutboundStatus.PACKED);
        order.setCarrier(Carrier.GHN);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orders.save(order)).thenReturn(order);
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of());

        service.updateTracking(21L, new UpdateTrackingRequest(Carrier.GHN, " TRACK-21 "));

        assertEquals(Carrier.GHN, order.getCarrier());
        assertEquals("TRACK-21", order.getTrackingCode());
        verify(orders).save(order);
    }

    @Test
    void trackingRejectsCarrierChangesAndSelfPickup() {
        OutboundOrder order = order(OutboundStatus.PACKED);
        order.setCarrier(Carrier.VIETTEL_POST);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        assertThrows(BusinessException.class,
                () -> service.updateTracking(21L, new UpdateTrackingRequest(Carrier.GHN, "TRACK-21")));
        assertEquals(Carrier.VIETTEL_POST, order.getCarrier());
        order.setCarrier(Carrier.SELF_PICKUP);
        assertThrows(BusinessException.class,
                () -> service.updateTracking(21L, new UpdateTrackingRequest(Carrier.GHN, "TRACK-21")));
        verify(orders, org.mockito.Mockito.never()).save(order);
    }

    @Test
    void orderCannotBePackedUntilEveryItemHasActualQuantity() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item(BigDecimal.TEN, null)));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.markPacked(21L));

        assertEquals("ORDER_NOT_FULLY_PICKED", exception.getCode());
        assertEquals(OutboundStatus.PREPARING, order.getStatus());
        verify(orders, org.mockito.Mockito.never()).save(order);
    }

    @Test
    void fullyPickedOrderCanBePacked() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orders.save(order)).thenReturn(order);
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(item(BigDecimal.TEN, new BigDecimal("9"))));

        var response = service.markPacked(21L);

        assertEquals(OutboundStatus.PACKED, response.status());
        assertEquals(new BigDecimal("9"), response.items().getFirst().quantityActual());
    }

    @Test
    void actualPickedQuantityMustStayBetweenZeroAndRequestedQuantity() {
        OutboundOrder order = order(OutboundStatus.PREPARING);
        OutboundOrderItem orderItem = item(BigDecimal.TEN, BigDecimal.TEN);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(orderItem));

        BusinessException negative = assertThrows(BusinessException.class,
                () -> service.updateActualQuantity(21L, 31L,
                        new UpdateOutboundActualQuantityRequest(new BigDecimal("-1"), null)));
        BusinessException aboveRequested = assertThrows(BusinessException.class,
                () -> service.updateActualQuantity(21L, 31L,
                        new UpdateOutboundActualQuantityRequest(new BigDecimal("11"), null)));

        assertEquals("INVALID_QUANTITY", negative.getCode());
        assertEquals("INVALID_QUANTITY", aboveRequested.getCode());
        assertEquals(BigDecimal.TEN, orderItem.getQuantityActual());
        verify(customers, org.mockito.Mockito.never()).findLockedById(8L);
        verify(inventories, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void packedOrderCanEnterDeliveryAndThenBeMarkedDelivered() {
        OutboundOrder order = order(OutboundStatus.PACKED);
        order.setCodAmount(new BigDecimal("250.00"));
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orders.save(order)).thenReturn(order);
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of());
        when(customers.findById(8L)).thenReturn(Optional.of(new Customer()));

        service.markInDelivery(21L, "staff@example.com");
        assertEquals(OutboundStatus.IN_DELIVERY, order.getStatus());
        assertEquals(CodStatus.PENDING_RECONCILE, order.getCodStatus());

        service.markDelivered(21L);
        assertEquals(OutboundStatus.DELIVERED, order.getStatus());
        verify(orders, org.mockito.Mockito.times(2)).save(order);
    }

    @Test
    void deliveredOrderCannotSkipTheInDeliveryState() {
        OutboundOrder order = order(OutboundStatus.PACKED);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.markDelivered(21L));

        assertEquals("INVALID_ORDER_STATUS", exception.getCode());
        assertEquals(OutboundStatus.PACKED, order.getStatus());
        verify(orders, org.mockito.Mockito.never()).save(order);
    }

    @Test
    void handoverReportContainsTheActualPickedQuantity() {
        OutboundOrder order = order(OutboundStatus.IN_DELIVERY);
        OutboundOrderItem pickedItem = item(new BigDecimal("10"), new BigDecimal("8"));
        when(orders.findById(21L)).thenReturn(Optional.of(order));
        when(orderItems.findByOrderIdOrderById(21L)).thenReturn(List.of(pickedItem));

        var report = service.getHandoverReport(21L);

        assertEquals(OutboundStatus.IN_DELIVERY, report.status());
        assertEquals(1, report.items().size());
        assertEquals(new BigDecimal("10"), report.items().getFirst().quantityRequested());
        assertEquals(new BigDecimal("8"), report.items().getFirst().quantityActual());
    }

    private OutboundOrder order(OutboundStatus status) {
        OutboundOrder order = new OutboundOrder();
        order.setId(21L);
        order.setCustomerId(8L);
        order.setOrderCode("OUT-21");
        order.setStatus(status);
        order.setPaymentMethod(PaymentMethod.NO_COLLECTION);
        order.setCodAmount(BigDecimal.ZERO);
        order.setCodStatus(CodStatus.NONE);
        return order;
    }

    private OutboundOrderItem item(BigDecimal requested, BigDecimal actual) {
        OutboundOrderItem item = new OutboundOrderItem();
        item.setId(31L);
        item.setOrderId(21L);
        item.setProductId(11L);
        item.setQuantityRequested(requested);
        item.setQuantityActual(actual);
        return item;
    }

    private Inventory inventory(BigDecimal quantity, BigDecimal allocated) {
        Inventory inventory = new Inventory();
        inventory.setCustomerId(8L);
        inventory.setProductId(11L);
        inventory.setQuantity(quantity);
        inventory.setAllocatedQuantity(allocated);
        return inventory;
    }

    private void stubCustomerIdentity() throws Exception {
        User user = new User();
        user.setId(5L);
        Customer customer = new Customer();
        setId(customer, 8L);
        customer.setUserId(5L);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
    }

    private CreateOutboundOrderRequest validRequest(Carrier carrier, PaymentMethod method, BigDecimal codAmount) {
        return new CreateOutboundOrderRequest("Receiver", "0900000000", "Address", method,
                carrier, codAmount, null, List.of(new OutboundItemRequest(11L, BigDecimal.ONE)));
    }

    private void setId(Object entity, Long id) throws Exception {
        Field field = entity.getClass().getDeclaredField("id");
        field.setAccessible(true);
        field.set(entity, id);
    }
}
