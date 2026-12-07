package com.warehouse.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.InboundStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inbound.model.InboundReceipt;
import com.warehouse.inbound.model.InboundReceiptItem;
import com.warehouse.inbound.repository.InboundReceiptItemProjection;
import com.warehouse.inbound.repository.InboundReceiptItemRepository;
import com.warehouse.inbound.repository.InboundReceiptRepository;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.service.InventoryMovementRecorder;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.product.model.Product;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.zone.service.WarehouseZoneCapacityService;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class InboundReceiptServiceImplTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"   "})
    void internalRejectionRequiresNonBlankReason(String reason) {
        InboundReceipt receipt = new InboundReceipt();
        receipt.setStatus(InboundStatus.RECEIVING);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(receipt));
        for (String role : List.of("ADMIN", "WAREHOUSE_STAFF")) {
            BusinessException error = assertThrows(BusinessException.class,
                    () -> service.cancel(4L, "staff@example.com", role,
                            new com.warehouse.inbound.dto.CancelInboundReceiptRequest(reason)));
            assertEquals("REJECTION_REASON_REQUIRED", error.getCode());
            assertEquals(InboundStatus.RECEIVING, receipt.getStatus());
        }
        verify(receiptRepository, never()).saveAndFlush(any());
    }

    private final InboundReceiptRepository receiptRepository = mock(InboundReceiptRepository.class);
    private final InboundReceiptItemRepository itemRepository = mock(InboundReceiptItemRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final InventoryRepository inventoryRepository = mock(InventoryRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final InboundReceiptServiceImpl service = new InboundReceiptServiceImpl(
            receiptRepository,
            itemRepository,
            customerRepository,
            productRepository,
            userRepository,
            inventoryRepository,
            mock(InventoryMovementRecorder.class),
            mock(InvoiceRepository.class));

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(value = com.warehouse.common.enums.UserRole.class, names = {"ADMIN", "WAREHOUSE_STAFF"})
    void confirmAddsOnlyGoodReceivedQuantityToInventory(com.warehouse.common.enums.UserRole role) {
        InboundReceipt receipt = new InboundReceipt();
        org.springframework.test.util.ReflectionTestUtils.setField(receipt, "id", 4L);
        receipt.setCustomerId(2L);
        receipt.setReceiptCode("NK-TEST-4");
        receipt.setStatus(InboundStatus.RECEIVING);
        InboundReceiptItem item = new InboundReceiptItem();
        item.setProductId(15L);
        item.setExpectedQuantity(new BigDecimal("200"));
        item.setActualQuantity(new BigDecimal("196"));
        item.setDamagedQuantity(new BigDecimal("4"));
        item.setLocationCode("ZA-R04-S02-B12");
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(receipt));
        when(customerRepository.findLockedById(2L)).thenReturn(Optional.of(mock(Customer.class)));
        when(itemRepository.findByReceiptIdOrderById(4L)).thenReturn(List.of(item));
        Product product = new Product();
        product.setVolumeM3(new BigDecimal("0.01"));
        when(productRepository.findById(15L)).thenReturn(Optional.of(product));
        com.warehouse.inventory.model.Inventory existingInventory = new com.warehouse.inventory.model.Inventory();
        existingInventory.setQuantity(BigDecimal.ZERO);
        when(inventoryRepository.findByCustomerIdAndProductId(2L, 15L)).thenReturn(Optional.of(existingInventory));
        User staff = new User();
        staff.setId(21L);
        staff.setFullName("Nguyễn Văn Kiểm");
        staff.setRole(role);
        when(userRepository.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(staff));
        when(userRepository.findById(21L)).thenReturn(Optional.of(staff));
        InboundReceiptItemProjection itemView = countedItemView();
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemView));
        Customer customer = new Customer();
        customer.setBusinessName("Warehouse Customer");
        when(customerRepository.findById(2L)).thenReturn(Optional.of(customer));

        var response = service.confirm(4L, "staff@example.com");
        assertEquals(21L, response.confirmedBy());
        assertEquals("Nguyễn Văn Kiểm", response.confirmedByName());
        assertEquals(role.name(), response.confirmedByRole());

        verify(inventoryRepository).addReceivedQuantity(
                eq(2L),
                eq(15L),
                eq(new BigDecimal("196")),
                eq("ZA-R04-S02-B12"),
                any());
        verify(receiptRepository).saveAndFlush(receipt);
    }

    @Test
    void confirmRejectsReceiptUntilEveryItemHasBeenCounted() {
        InboundReceipt receipt = receivingReceipt();
        InboundReceiptItem uncounted = new InboundReceiptItem();
        uncounted.setProductId(15L);
        uncounted.setExpectedQuantity(new BigDecimal("200"));
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(receipt));
        when(customerRepository.findLockedById(2L)).thenReturn(Optional.of(mock(Customer.class)));
        when(itemRepository.findByReceiptIdOrderById(4L)).thenReturn(List.of(uncounted));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.confirm(4L, "staff@example.com"));

        assertEquals("RECEIPT_NOT_FULLY_COUNTED", exception.getCode());
        verify(inventoryRepository, never()).addReceivedQuantity(any(), any(), any(), any(), any());
        verify(receiptRepository, never()).saveAndFlush(any(InboundReceipt.class));
    }

    @Test
    void confirmedReceiptCannotBeConfirmedAgain() {
        InboundReceipt receipt = receivingReceipt();
        when(receipt.getStatus()).thenReturn(InboundStatus.CONFIRMED);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(Optional.of(receipt));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.confirm(4L, "staff@example.com"));

        assertEquals("INVALID_RECEIPT_STATUS", exception.getCode());
        verify(inventoryRepository, never()).addReceivedQuantity(any(), any(), any(), any(), any());
    }

    private InboundReceipt receivingReceipt() {
        InboundReceipt receipt = mock(InboundReceipt.class);
        when(receipt.getId()).thenReturn(4L);
        when(receipt.getCustomerId()).thenReturn(2L);
        when(receipt.getReceiptCode()).thenReturn("NK-TEST-4");
        when(receipt.getStatus()).thenReturn(InboundStatus.RECEIVING);
        return receipt;
    }

    private InboundReceiptItemProjection countedItemView() {
        InboundReceiptItemProjection item = mock(InboundReceiptItemProjection.class);
        when(item.getItemId()).thenReturn(1L);
        when(item.getProductId()).thenReturn(15L);
        when(item.getSku()).thenReturn("SKU-15");
        when(item.getProductName()).thenReturn("Test Product");
        when(item.getUnit()).thenReturn("unit");
        when(item.getExpectedQuantity()).thenReturn(new BigDecimal("200"));
        when(item.getActualQuantity()).thenReturn(new BigDecimal("196"));
        when(item.getDamagedQuantity()).thenReturn(new BigDecimal("4"));
        when(item.getLocationCode()).thenReturn("ZA-R04-S02-B12");
        return item;
    }
}
