package com.warehouse.inbound.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.InboundStatus;
import com.warehouse.common.enums.ProductStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inbound.dto.CreateInboundReceiptRequest;
import com.warehouse.inbound.dto.CancelInboundReceiptRequest;
import com.warehouse.inbound.dto.InboundItemRequest;
import com.warehouse.inbound.dto.InboundCountingRequest;
import com.warehouse.inbound.dto.InboundScanRequest;
import com.warehouse.inbound.dto.StartInboundReceiptRequest;
import com.warehouse.inbound.dto.UpdateInboundActualQuantityRequest;
import com.warehouse.inbound.dto.UpdateInboundReceiptRequest;
import com.warehouse.inbound.model.InboundReceipt;
import com.warehouse.inbound.model.InboundReceiptItem;
import com.warehouse.inbound.repository.InboundReceiptItemProjection;
import com.warehouse.inbound.repository.InboundReceiptItemRepository;
import com.warehouse.inbound.repository.InboundReceiptRepository;
import com.warehouse.inbound.repository.InboundReceiptSummaryProjection;
import com.warehouse.inbound.repository.InboundStatusCountsProjection;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.model.Inventory;
import com.warehouse.inventory.service.InventoryMovementRecorder;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.product.model.Product;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

class InboundReceiptQueryCoverageTest {
    private final InboundReceiptRepository receiptRepository = mock(InboundReceiptRepository.class);
    private final InboundReceiptItemRepository itemRepository = mock(InboundReceiptItemRepository.class);
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final ProductRepository productRepository = mock(ProductRepository.class);
    private final InventoryRepository inventoryRepository = mock(InventoryRepository.class);
    private final InventoryMovementRecorder movementRecorder = mock(InventoryMovementRecorder.class);
    private final InboundReceiptServiceImpl service = new InboundReceiptServiceImpl(
            receiptRepository,
            itemRepository,
            customerRepository,
            productRepository,
            userRepository,
            inventoryRepository,
            movementRecorder,
            mock(InvoiceRepository.class));

    @Test
    void receiptSearchNormalizesFiltersAndMapsProjection() {
        LocalDate from = LocalDate.of(2026, 11, 1);
        LocalDate to = LocalDate.of(2026, 11, 30);
        var pageable = PageRequest.of(0, 10);
        InboundReceiptSummaryProjection projection = mock(InboundReceiptSummaryProjection.class);
        when(projection.getStatus()).thenReturn(InboundStatus.RECEIVING.name());
        when(projection.getTimeSlot()).thenReturn(null);
        when(receiptRepository.searchReceipts(
                        null,
                        InboundStatus.RECEIVING.name(),
                        from,
                        to,
                        "NK-1",
                        "A-01",
                        "MORNING",
                        pageable))
                .thenReturn(new PageImpl<>(List.of(projection), pageable, 1));

        var response = service.getReceipts(
                "admin@example.com",
                "ADMIN",
                " receiving ",
                from,
                to,
                null,
                " NK-1 ",
                " A-01 ",
                " morning ",
                pageable);

        assertEquals(1, response.totalElements());
        assertEquals(InboundStatus.RECEIVING, response.content().get(0).status());
        verify(receiptRepository).searchReceipts(
                null,
                "RECEIVING",
                from,
                to,
                "NK-1",
                "A-01",
                "MORNING",
                pageable);
    }

    @Test
    void receiptSearchRejectsReversedDateRange() {
        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.getReceipts(
                        "admin@example.com",
                        "ADMIN",
                        null,
                        LocalDate.of(2026, 12, 2),
                        LocalDate.of(2026, 12, 1),
                        null,
                        null,
                        null,
                        null,
                        PageRequest.of(0, 10)));

        assertEquals("VALIDATION_ERROR", exception.getCode());
    }

    @Test
    void statusCountsReturnsRepositoryCountsForAdmin() {
        InboundStatusCountsProjection counts = mock(InboundStatusCountsProjection.class);
        when(counts.getAllCount()).thenReturn(7L);
        when(counts.getScheduled()).thenReturn(2L);
        when(counts.getReceiving()).thenReturn(1L);
        when(counts.getConfirmed()).thenReturn(3L);
        when(counts.getCancelled()).thenReturn(1L);
        when(receiptRepository.getStatusCounts(null, null, null)).thenReturn(counts);

        var response = service.getStatusCounts("admin@example.com", "ADMIN", null, null);

        assertEquals(7L, response.all());
        assertEquals(2L, response.scheduled());
        assertEquals(1L, response.receiving());
        assertEquals(3L, response.confirmed());
        assertEquals(1L, response.cancelled());
    }

    @Test
    void createRejectsStaffAndAdminRequestWithoutCustomerId() {
        var request = createRequest(10L, 10L);
        BusinessException staff = assertThrows(
                BusinessException.class,
                () -> service.create("staff@example.com", "WAREHOUSE_STAFF", request));
        BusinessException missingCustomer = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", "ADMIN", createRequest(null, 10L)));

        assertEquals("FORBIDDEN", staff.getCode());
        assertEquals("VALIDATION_ERROR", missingCustomer.getCode());
    }

    @Test
    void createRejectsDuplicateProductIdsBeforeWritingReceipt() {
        when(customerRepository.existsById(5L)).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("admin@example.com"))
                .thenReturn(java.util.Optional.of(new com.warehouse.user.model.User()));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", "ADMIN", createRequest(5L, 10L, 10L)));

        assertEquals("DUPLICATE_RECEIPT_ITEM", exception.getCode());
        org.mockito.Mockito.verifyNoInteractions(receiptRepository, itemRepository);
    }

    @Test
    void createSchedulesReceiptAndTrimsOptionalFields() {
        Customer customer = customer(5L, "100");
        User user = new User();
        user.setId(8L);
        Product product = product(10L, 5L, ProductStatus.ACTIVE, "0.01");
        when(customerRepository.existsById(5L)).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(java.util.Optional.of(user));
        when(customerRepository.findLockedById(5L)).thenReturn(java.util.Optional.of(customer));
        when(customerRepository.sumStoredVolume(5L)).thenReturn(BigDecimal.ONE);
        when(customerRepository.sumReservedInboundVolume(5L)).thenReturn(BigDecimal.ONE);
        when(productRepository.findById(10L)).thenReturn(java.util.Optional.of(product));
        when(receiptRepository.saveAndFlush(any(InboundReceipt.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(itemRepository.findItemViews(null)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer));

        CreateInboundReceiptRequest request = new CreateInboundReceiptRequest(
                5L,
                LocalDateTime.of(2026, 12, 2, 9, 0),
                " AB-123 ",
                null,
                " note ",
                List.of(new InboundItemRequest(10L, new BigDecimal("5"), " item ")),
                " DOCK-1 ",
                " Truck ",
                null);
        var response = service.create("admin@example.com", "ADMIN", request);

        assertEquals(InboundStatus.SCHEDULED, response.status());
        assertEquals("AB-123", response.vehiclePlate());
        assertEquals("DOCK-1", response.dockCode());
        assertEquals("note", response.note());
        var items = org.mockito.ArgumentCaptor.forClass(List.class);
        verify(itemRepository).saveAllAndFlush(items.capture());
        InboundReceiptItem savedItem = (InboundReceiptItem) items.getValue().get(0);
        assertEquals(new BigDecimal("5"), savedItem.getExpectedQuantity());
        assertEquals("item", savedItem.getNote());
    }

    @Test
        void createRejectsHiddenProductAndCapacityOverflowForCustomer() {
        Customer customer = customer(5L, "100");
        User user = new User();
        user.setId(8L);
        when(customerRepository.existsById(5L)).thenReturn(true);
        when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(java.util.Optional.of(user));
        when(customerRepository.findLockedById(5L)).thenReturn(java.util.Optional.of(customer));
        when(customerRepository.sumStoredVolume(5L)).thenReturn(BigDecimal.ZERO);
        when(customerRepository.sumReservedInboundVolume(5L)).thenReturn(BigDecimal.ZERO);
        Product hidden = product(10L, 5L, ProductStatus.HIDDEN, "0.01");
        when(productRepository.findById(10L)).thenReturn(java.util.Optional.of(hidden));

        BusinessException hiddenProduct = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", "ADMIN", createRequest(5L, 10L)));
        assertEquals("VALIDATION_ERROR", hiddenProduct.getCode());

        Product active = product(11L, 5L, ProductStatus.ACTIVE, "1");
        when(productRepository.findById(11L)).thenReturn(java.util.Optional.of(active));
        Customer smallCustomer = customer(5L, "0.5");
        when(customerRepository.findLockedById(5L)).thenReturn(java.util.Optional.of(smallCustomer));
        when(customerRepository.sumStoredVolume(5L)).thenReturn(new BigDecimal("0.3"));
        when(customerRepository.sumReservedInboundVolume(5L)).thenReturn(new BigDecimal("0.1"));
        BusinessException overflow = assertThrows(
                BusinessException.class,
                () -> service.create("admin@example.com", "ADMIN", createRequest(5L, 11L)));
        assertEquals("CAPACITY_EXCEEDED", overflow.getCode());
        verify(receiptRepository, never()).saveAndFlush(any(InboundReceipt.class));
    }

    @Test
    void startMovesScheduledReceiptIntoReceivingAndUpdatesDock() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));

        var response = service.start(4L, new StartInboundReceiptRequest(" DOCK-2 ", null));

        assertEquals(InboundStatus.RECEIVING, receipt.getStatus());
        assertEquals("DOCK-2", response.dockCode());
        verify(receiptRepository).saveAndFlush(receipt);
    }

    @Test
    void cancelAppendsReasonToExistingNote() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        receipt.setNote("Original note");
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));

        var response = service.cancel(
                4L,
                "admin@example.com",
                "ADMIN",
                new CancelInboundReceiptRequest("  Damaged packaging  "));

        assertEquals(InboundStatus.CANCELLED, receipt.getStatus());
        assertEquals("Original note\nLý do từ chối: Damaged packaging", response.note());
    }

    @Test
    void scanAddsDefaultUnitWhenCurrentCountIsNull() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        Product product = product(10L, 5L, ProductStatus.ACTIVE, "0.01");
        InboundReceiptItem item = new InboundReceiptItem();
        ReflectionTestUtils.setField(item, "id", 20L);
        item.setProductId(10L);
        item.setExpectedQuantity(new BigDecimal("5"));
        InboundReceiptItemProjection itemView = itemView(20L, 10L, new BigDecimal("1"));
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(productRepository.findAllByCustomerIdAndBarcodeIgnoreCase(5L, "BAR-10"))
                .thenReturn(List.of(product));
        when(itemRepository.findByReceiptIdAndProductId(4L, 10L)).thenReturn(java.util.Optional.of(item));
        when(itemRepository.saveAndFlush(item)).thenReturn(item);
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemView));

        var response = service.scan(4L, new InboundScanRequest(" BAR-10 ", null));

        assertEquals(BigDecimal.ONE, item.getActualQuantity());
        assertEquals(new BigDecimal("1"), response.actualQuantity());
        verify(itemRepository).saveAndFlush(item);
    }

    @Test
    void scanRejectsMissingOrAmbiguousBarcode() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(productRepository.findAllByCustomerIdAndBarcodeIgnoreCase(5L, "MISSING"))
                .thenReturn(List.of());
        BusinessException missing = assertThrows(
                BusinessException.class,
                () -> service.scan(4L, new InboundScanRequest("MISSING", BigDecimal.ONE)));
        assertEquals("PRODUCT_NOT_FOUND", missing.getCode());

        when(productRepository.findAllByCustomerIdAndBarcodeIgnoreCase(5L, "DUP"))
                .thenReturn(List.of(
                        product(10L, 5L, ProductStatus.ACTIVE, "0.01"),
                        product(11L, 5L, ProductStatus.ACTIVE, "0.01")));
        BusinessException ambiguous = assertThrows(
                BusinessException.class,
                () -> service.scan(4L, new InboundScanRequest("DUP", BigDecimal.ONE)));
        assertEquals("BARCODE_AMBIGUOUS", ambiguous.getCode());
    }

    @Test
    void discrepancyReportSkipsUncountedAndNoVarianceItems() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.CONFIRMED);
        InboundReceiptItemProjection uncounted = itemView(1L, 10L, null);
        InboundReceiptItemProjection shortage = itemView(2L, 11L, new BigDecimal("7"));
        when(shortage.getExpectedQuantity()).thenReturn(new BigDecimal("10"));
        when(shortage.getDamagedQuantity()).thenReturn(new BigDecimal("2"));
        InboundReceiptItemProjection exact = itemView(3L, 12L, new BigDecimal("4"));
        when(exact.getExpectedQuantity()).thenReturn(new BigDecimal("4"));
        when(exact.getDamagedQuantity()).thenReturn(BigDecimal.ZERO);
        when(receiptRepository.findById(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(uncounted, shortage, exact));

        var report = service.getDiscrepancyReport(4L, "admin@example.com", "ADMIN");

        assertEquals(1, report.items().size());
        assertEquals(new BigDecimal("1"), report.totalShortage());
        assertEquals(new BigDecimal("2"), report.totalDamaged());
    }

    @Test
    void getByIdBuildsDetailForAuthorizedAdmin() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        when(receiptRepository.findById(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));

        var response = service.getById(4L, "admin@example.com", "ADMIN");

        assertEquals(4L, response.id());
        assertEquals("Warehouse Customer", response.customerName());
        assertEquals(BigDecimal.ZERO, response.declaredTotal());
    }

    @Test
    void updateRejectsReceiptOutsideScheduledStatus() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        mockOwner();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(
                        4L,
                        "owner@example.com",
                        new UpdateInboundReceiptRequest(
                                LocalDateTime.of(2026, 12, 3, 9, 0), null, null, null, null)));

        assertEquals("INVALID_RECEIPT_STATUS", exception.getCode());
    }

    @Test
    void addItemRejectsProductAlreadyOnReceipt() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        mockOwner();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByReceiptIdAndProductId(4L, 10L))
                .thenReturn(java.util.Optional.of(new InboundReceiptItem()));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.addItem(4L, "owner@example.com", new InboundItemRequest(10L, BigDecimal.ONE)));

        assertEquals("DUPLICATE_RECEIPT_ITEM", exception.getCode());
    }

    @Test
    void updateItemReportsMissingItemAndDeleteProtectsLastReceiptItem() {
        mockOwner();
        InboundReceipt scheduled = receipt(4L, 5L, InboundStatus.SCHEDULED);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(scheduled));
        when(itemRepository.findByIdAndReceiptId(20L, 4L)).thenReturn(java.util.Optional.empty());
        BusinessException missing = assertThrows(
                BusinessException.class,
                () -> service.updateItem(
                        4L,
                        20L,
                        "owner@example.com",
                        new com.warehouse.inbound.dto.UpdateInboundItemRequest(BigDecimal.ONE, null)));
        assertEquals("INBOUND_ITEM_NOT_FOUND", missing.getCode());

        InboundReceiptItem item = new InboundReceiptItem();
        when(itemRepository.findByIdAndReceiptId(20L, 4L)).thenReturn(java.util.Optional.of(item));
        when(itemRepository.countByReceiptId(4L)).thenReturn(1L);
        BusinessException lastItem = assertThrows(
                BusinessException.class,
                () -> service.deleteItem(4L, 20L, "owner@example.com"));
        assertEquals("RECEIPT_REQUIRES_ITEM", lastItem.getCode());
    }

    @Test
    void actualQuantityAndCountingRequireReceivingStatusAndExactItemSet() {
        InboundReceipt scheduled = receipt(4L, 5L, InboundStatus.SCHEDULED);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(scheduled));
        BusinessException wrongStatus = assertThrows(
                BusinessException.class,
                () -> service.updateActualQuantity(
                        4L,
                        20L,
                        new UpdateInboundActualQuantityRequest(BigDecimal.ONE, null, null, null)));
        assertEquals("INVALID_RECEIPT_STATUS", wrongStatus.getCode());

        InboundReceipt receiving = receipt(4L, 5L, InboundStatus.RECEIVING);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receiving));
        when(itemRepository.findByReceiptIdOrderById(4L)).thenReturn(List.of(new InboundReceiptItem()));
        BusinessException incomplete = assertThrows(
                BusinessException.class,
                () -> service.saveCounting(4L, new InboundCountingRequest(List.of())));
        assertEquals("VALIDATION_ERROR", incomplete.getCode());
    }

    @Test
    void customerReceiptSearchAndStatusCountsAreScopedToOwnCustomer() {
        mockOwner();
        var pageable = PageRequest.of(0, 10);
        InboundStatusCountsProjection counts = mock(InboundStatusCountsProjection.class);
        when(receiptRepository.searchReceipts(
                        5L, null, null, null, null, null, null, pageable))
                .thenReturn(new PageImpl<>(List.of(), pageable, 0));
        when(customerRepository.existsById(5L)).thenReturn(true);
        when(receiptRepository.getStatusCounts(5L, null, null)).thenReturn(counts);

        assertEquals(0, service.getReceipts(
                "owner@example.com", "CUSTOMER", null, null, null, 999L, null, null, null, pageable)
                .totalElements());
        service.getStatusCounts("owner@example.com", "CUSTOMER", null, null);

        verify(receiptRepository).searchReceipts(5L, null, null, null, null, null, null, pageable);
        verify(receiptRepository).getStatusCounts(5L, null, null);
    }

    @Test
    void updateAppliesLegacyVehicleFieldsAndTrimsOptionalValues() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        mockOwner();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));

        var result = service.update(
                4L,
                "owner@example.com",
                new UpdateInboundReceiptRequest(
                        LocalDateTime.of(2026, 12, 3, 10, 0), " TRUCK-2 ", null, " note ", null));

        assertEquals("TRUCK-2", result.vehiclePlate());
        assertEquals("note", result.note());
        assertEquals(null, receipt.getVehicleId());
        verify(receiptRepository).saveAndFlush(receipt);
    }

    @Test
    void addItemAcceptsOwnedSizedActiveProductAtExactCapacityBoundary() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        Product product = product(10L, 5L, ProductStatus.ACTIVE, "1");
        Customer customer = customer(5L, "2");
        mockOwner();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByReceiptIdAndProductId(4L, 10L)).thenReturn(java.util.Optional.empty());
        when(customerRepository.findLockedById(5L)).thenReturn(java.util.Optional.of(customer));
        when(productRepository.findById(10L)).thenReturn(java.util.Optional.of(product));
        when(customerRepository.sumStoredVolume(5L)).thenReturn(BigDecimal.ONE);
        when(customerRepository.sumReservedInboundVolume(5L)).thenReturn(BigDecimal.ZERO);
        InboundReceiptItem saved = new InboundReceiptItem();
        ReflectionTestUtils.setField(saved, "id", 22L);
        saved.setProductId(10L);
        saved.setExpectedQuantity(BigDecimal.ONE);
        when(itemRepository.saveAndFlush(any(InboundReceiptItem.class))).thenReturn(saved);
        InboundReceiptItemProjection itemProjection = itemView(22L, 10L, null);
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemProjection));

        var response = service.addItem(
                4L, "owner@example.com", new InboundItemRequest(10L, BigDecimal.ONE, " note "));

        assertEquals(22L, response.itemId());
        verify(itemRepository).saveAndFlush(any(InboundReceiptItem.class));
    }

    @Test
    void updateItemChecksCapacityDeltaAndPersistsTrimmedNote() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        InboundReceiptItem item = new InboundReceiptItem();
        ReflectionTestUtils.setField(item, "id", 20L);
        item.setProductId(10L);
        item.setExpectedQuantity(BigDecimal.ONE);
        Product product = product(10L, 5L, ProductStatus.ACTIVE, "1");
        mockOwner();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByIdAndReceiptId(20L, 4L)).thenReturn(java.util.Optional.of(item));
        when(productRepository.findById(10L)).thenReturn(java.util.Optional.of(product));
        when(customerRepository.findLockedById(5L)).thenReturn(java.util.Optional.of(customer(5L, "10")));
        when(customerRepository.sumStoredVolume(5L)).thenReturn(BigDecimal.ONE);
        when(customerRepository.sumReservedInboundVolume(5L)).thenReturn(BigDecimal.ONE);
        InboundReceiptItemProjection itemProjection = itemView(20L, 10L, null);
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemProjection));

        var response = service.updateItem(
                4L, 20L, "owner@example.com", new com.warehouse.inbound.dto.UpdateInboundItemRequest(
                        new BigDecimal("2"), " updated "));

        assertEquals(new BigDecimal("2"), item.getExpectedQuantity());
        assertEquals("updated", item.getNote());
        assertEquals(20L, response.itemId());
        verify(itemRepository).saveAndFlush(item);
    }

    @Test
    void deleteItemRemovesAnItemWhenReceiptHasMoreThanOne() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.SCHEDULED);
        InboundReceiptItem item = new InboundReceiptItem();
        mockOwner();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByIdAndReceiptId(20L, 4L)).thenReturn(java.util.Optional.of(item));
        when(itemRepository.countByReceiptId(4L)).thenReturn(2L);

        service.deleteItem(4L, 20L, "owner@example.com");

        verify(itemRepository).delete(item);
    }

    @Test
    void actualQuantityUpdatesOptionalFieldsAndNormalizesLocation() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        InboundReceiptItem item = new InboundReceiptItem();
        ReflectionTestUtils.setField(item, "id", 20L);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByIdAndReceiptId(20L, 4L)).thenReturn(java.util.Optional.of(item));
        InboundReceiptItemProjection itemProjection = itemView(20L, 10L, new BigDecimal("4"));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemProjection));

        var response = service.updateActualQuantity(
                4L,
                20L,
                new UpdateInboundActualQuantityRequest(
                        new BigDecimal("4"), new BigDecimal("1"), " za-r04-s02-b12 ", " counted "));

        assertEquals(new BigDecimal("4"), item.getActualQuantity());
        assertEquals(new BigDecimal("1"), item.getDamagedQuantity());
        assertEquals("ZA-R04-S02-B12", item.getLocationCode());
        assertEquals("counted", item.getNote());
        assertEquals(20L, response.itemId());
    }

    @Test
    void actualQuantityRejectsMalformedLocationAndCountingRejectsDuplicateIds() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        InboundReceiptItem item = new InboundReceiptItem();
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByIdAndReceiptId(20L, 4L)).thenReturn(java.util.Optional.of(item));
        BusinessException invalidLocation = assertThrows(
                BusinessException.class,
                () -> service.updateActualQuantity(
                        4L, 20L, new UpdateInboundActualQuantityRequest(BigDecimal.ONE, null, "bad", null)));
        assertEquals("VALIDATION_ERROR", invalidLocation.getCode());

        BusinessException duplicateCount = assertThrows(
                BusinessException.class,
                () -> service.saveCounting(
                        4L,
                        new InboundCountingRequest(List.of(
                                new InboundCountingRequest.ItemCount(20L, BigDecimal.ONE, null, "ZA-R1", null),
                                new InboundCountingRequest.ItemCount(20L, BigDecimal.ONE, null, "ZA-R1", null)))));
        assertEquals("VALIDATION_ERROR", duplicateCount.getCode());
    }

    @Test
    void saveCountingMapsNullDamagedQuantityToZero() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        InboundReceiptItem item = new InboundReceiptItem();
        ReflectionTestUtils.setField(item, "id", 20L);
        item.setExpectedQuantity(new BigDecimal("5"));
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(itemRepository.findByReceiptIdOrderById(4L)).thenReturn(List.of(item));
        InboundReceiptItemProjection itemProjection = itemView(20L, 10L, new BigDecimal("4"));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemProjection));
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));

        service.saveCounting(
                4L,
                new InboundCountingRequest(List.of(
                        new InboundCountingRequest.ItemCount(20L, new BigDecimal("4"), null, "ZA-R04-S02-B12", null))));

        assertEquals(new BigDecimal("4"), item.getActualQuantity());
        assertEquals(BigDecimal.ZERO, item.getDamagedQuantity());
        assertEquals("ZA-R04-S02-B12", item.getLocationCode());
        verify(itemRepository).saveAllAndFlush(List.of(item));
    }

    @Test
    void scanRejectsAProductThatIsNotOnTheReceipt() {
        InboundReceipt receipt = receipt(4L, 5L, InboundStatus.RECEIVING);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receipt));
        when(productRepository.findAllByCustomerIdAndBarcodeIgnoreCase(5L, "BAR-10"))
                .thenReturn(List.of(product(10L, 5L, ProductStatus.ACTIVE, "0.01")));
        when(itemRepository.findByReceiptIdAndProductId(4L, 10L)).thenReturn(java.util.Optional.empty());

        BusinessException exception = assertThrows(
                BusinessException.class, () -> service.scan(4L, new InboundScanRequest(" BAR-10 ", BigDecimal.ONE)));

        assertEquals("INBOUND_ITEM_NOT_FOUND", exception.getCode());
    }

    @Test
    void startAcceptsNullRequestAndConfirmAddsReceivedQuantity() {
        InboundReceipt scheduled = receipt(4L, 5L, InboundStatus.SCHEDULED);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(scheduled));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));
        service.start(4L, null);

        InboundReceipt receiving = receipt(4L, 5L, InboundStatus.RECEIVING);
        InboundReceiptItem item = new InboundReceiptItem();
        item.setProductId(10L);
        item.setActualQuantity(new BigDecimal("3"));
        item.setDamagedQuantity(BigDecimal.ZERO);
        item.setLocationCode("ZA-R04-S02-B12");
        User actor = new User();
        actor.setId(8L);
        Inventory after = inventory(31L, new BigDecimal("3"), "ZA-R04-S02-B12");
        Product product = product(10L, 5L, ProductStatus.ACTIVE, "0.01");
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receiving));
        when(itemRepository.findByReceiptIdOrderById(4L)).thenReturn(List.of(item));
        when(customerRepository.findLockedById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));
        when(userRepository.findByEmailIgnoreCase("staff@example.com")).thenReturn(java.util.Optional.of(actor));
        when(inventoryRepository.findByCustomerIdAndProductId(5L, 10L))
                .thenReturn(java.util.Optional.empty(), java.util.Optional.of(after));
        when(productRepository.findById(10L)).thenReturn(java.util.Optional.of(product));
        InboundReceiptItemProjection itemProjection = itemView(20L, 10L, new BigDecimal("3"));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of(itemProjection));
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));

        var result = service.confirm(4L, "staff@example.com");

        assertEquals(InboundStatus.CONFIRMED, receiving.getStatus());
        assertEquals(4L, result.id());
        verify(inventoryRepository).addReceivedQuantity(
                5L, 10L, new BigDecimal("3"), "ZA-R04-S02-B12", receiving.getReceivedAt());
        verify(movementRecorder).record(
                5L, 10L, 31L, "INBOUND", new BigDecimal("3"), BigDecimal.ZERO, new BigDecimal("3"),
                null, "ZA-R04-S02-B12", "INBOUND_RECEIPT", 4L, 8L, "Xác nhận nhập NK-TEST-4");
    }

    @Test
    void customerCannotCancelReceivingReceiptAndAdminMustProvideReason() {
        mockOwner();
        InboundReceipt receiving = receipt(4L, 5L, InboundStatus.RECEIVING);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(receiving));
        BusinessException forbidden = assertThrows(
                BusinessException.class, () -> service.cancel(4L, "owner@example.com", "CUSTOMER", null));
        assertEquals("INVALID_RECEIPT_STATUS", forbidden.getCode());

        InboundReceipt scheduled = receipt(4L, 5L, InboundStatus.SCHEDULED);
        when(receiptRepository.findByIdForUpdate(4L)).thenReturn(java.util.Optional.of(scheduled));
        when(itemRepository.findItemViews(4L)).thenReturn(List.of());
        when(customerRepository.findById(5L)).thenReturn(java.util.Optional.of(customer(5L, "100")));
        BusinessException missingReason = assertThrows(BusinessException.class,
                () -> service.cancel(4L, "admin@example.com", "ADMIN", null));
        assertEquals("REJECTION_REASON_REQUIRED", missingReason.getCode());
        assertEquals(InboundStatus.SCHEDULED, scheduled.getStatus());
        assertEquals(null, scheduled.getNote());
    }

    private Inventory inventory(Long id, BigDecimal quantity, String locationCode) {
        Inventory inventory = new Inventory();
        ReflectionTestUtils.setField(inventory, "id", id);
        inventory.setCustomerId(5L);
        inventory.setProductId(10L);
        inventory.setQuantity(quantity);
        inventory.setAllocatedQuantity(BigDecimal.ZERO);
        inventory.setLocationCode(locationCode);
        return inventory;
    }

    private CreateInboundReceiptRequest createRequest(Long customerId, Long... productIds) {
        List<InboundItemRequest> items = java.util.Arrays.stream(productIds)
                .map(id -> new InboundItemRequest(id, BigDecimal.ONE))
                .toList();
        return new CreateInboundReceiptRequest(
                customerId,
                LocalDateTime.of(2026, 12, 2, 9, 0),
                null,
                null,
                null,
                items);
    }

    private Customer customer(Long id, String capacity) {
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", id);
        customer.setCapacityM3(new BigDecimal(capacity));
        customer.setBusinessName("Warehouse Customer");
        return customer;
    }

    private Product product(Long id, Long customerId, ProductStatus status, String volume) {
        Product product = new Product();
        ReflectionTestUtils.setField(product, "id", id);
        product.setCustomerId(customerId);
        product.setStatus(status);
        product.setVolumeM3(new BigDecimal(volume));
        return product;
    }

    private InboundReceipt receipt(Long id, Long customerId, InboundStatus status) {
        InboundReceipt receipt = new InboundReceipt();
        ReflectionTestUtils.setField(receipt, "id", id);
        receipt.setCustomerId(customerId);
        receipt.setReceiptCode("NK-TEST-" + id);
        receipt.setStatus(status);
        return receipt;
    }

    private InboundReceiptItemProjection itemView(Long itemId, Long productId, BigDecimal actual) {
        InboundReceiptItemProjection projection = mock(InboundReceiptItemProjection.class);
        when(projection.getItemId()).thenReturn(itemId);
        when(projection.getProductId()).thenReturn(productId);
        when(projection.getExpectedQuantity()).thenReturn(new BigDecimal("5"));
        when(projection.getActualQuantity()).thenReturn(actual);
        when(projection.getDamagedQuantity()).thenReturn(BigDecimal.ZERO);
        return projection;
    }

    private void mockOwner() {
        User user = new User();
        user.setId(7L);
        Customer owner = customer(5L, "100");
        when(userRepository.findByEmailIgnoreCase("owner@example.com"))
                .thenReturn(java.util.Optional.of(user));
        when(customerRepository.findByUserId(7L)).thenReturn(java.util.Optional.of(owner));
    }
}
