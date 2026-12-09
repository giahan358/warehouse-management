package com.warehouse.invoice.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.enums.PaymentStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.exception.ResourceNotFoundException;
import com.warehouse.email.service.EmailService;
import com.warehouse.invoice.dto.CreateInvoiceRequest;
import com.warehouse.invoice.dto.InvoiceDetailResponse;
import com.warehouse.invoice.dto.InvoiceLineRequest;
import com.warehouse.invoice.model.Invoice;
import com.warehouse.invoice.repository.InvoiceItemRepository;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.invoice.repository.InvoiceSummaryProjection;
import com.warehouse.invoice.model.InvoiceItem;
import com.warehouse.outbound.model.OutboundOrder;
import com.warehouse.outbound.repository.OutboundOrderRepository;
import com.warehouse.payment.model.Payment;
import com.warehouse.payment.repository.PaymentRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceImplTest {
    @org.junit.jupiter.api.BeforeEach
    void legacyCustomerHasNoPrepaidContract() {
        org.mockito.Mockito.lenient().when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("billing_mode='PREPAID'"),org.mockito.ArgumentMatchers.eq(Integer.class),org.mockito.ArgumentMatchers.eq(7L))).thenReturn(0);
    }
    @Mock private InvoiceRepository invoices;
    @Mock private InvoiceItemRepository items;
    @Mock private PaymentRepository payments;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;
    @Mock private OutboundOrderRepository orders;
    @Mock private EmailService emailService;
    @Mock private JdbcTemplate jdbc;
    @InjectMocks private InvoiceServiceImpl service;

    @Test
    void createCalculatesLineVatAndTotalOnServer() throws Exception {
        Customer customer = new Customer();
        setId(customer, 7L);
        customer.setBusinessName("Acme");
        when(customers.findById(7L)).thenReturn(Optional.of(customer));
        when(invoices.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice invoice = invocation.getArgument(0);
            invoice.setId(42L);
            return invoice;
        });

        CreateInvoiceRequest request = new CreateInvoiceRequest(7L, null, " Storage ", null, null, null,
                new BigDecimal("10"), List.of(new InvoiceLineRequest("Monthly storage", new BigDecimal("2.5"),
                        "m3", new BigDecimal("100.00"))));

        InvoiceDetailResponse response = service.create(request);

        assertEquals(new BigDecimal("250.00"), response.amount());
        assertEquals(new BigDecimal("25.00"), response.vatAmount());
        assertEquals(new BigDecimal("275.00"), response.totalAmount());
        assertEquals("Acme", response.customerName());
        assertEquals(1, response.items().size());
        assertEquals(new BigDecimal("250.00"), response.items().getFirst().lineAmount());
        ArgumentCaptor<Invoice> invoiceCaptor = ArgumentCaptor.forClass(Invoice.class);
        verify(invoices, org.mockito.Mockito.times(2)).save(invoiceCaptor.capture());
        assertEquals(new BigDecimal("275.00"), invoiceCaptor.getAllValues().getLast().getTotalAmount());
        verify(items).saveAll(any());
    }

    @Test
    void cancelsUnpaidInvoiceWhenNoSuccessfulPaymentExists() {
        Invoice invoice = new Invoice();
        invoice.setId(42L);
        invoice.setCustomerId(7L);
        invoice.setStatus(InvoiceStatus.UNPAID);
        when(invoices.findLockedById(42L)).thenReturn(Optional.of(invoice));
        when(payments.existsByInvoiceIdAndPaymentMethodAndStatus(42L, PaymentMethod.VNPAY, PaymentStatus.SUCCESS))
                .thenReturn(false);
        when(payments.existsByInvoiceIdAndPaymentMethodAndStatus(42L, PaymentMethod.COD, PaymentStatus.SUCCESS))
                .thenReturn(false);
        when(customers.findById(7L)).thenReturn(Optional.of(new Customer()));
        when(items.findByInvoiceIdOrderById(42L)).thenReturn(List.of());
        when(payments.findByInvoiceIdOrderByIdDesc(42L)).thenReturn(List.of());
        when(invoices.save(invoice)).thenReturn(invoice);

        InvoiceDetailResponse result = service.cancel(42L, "duplicate");

        assertEquals(InvoiceStatus.CANCELLED, result.status());
        assertEquals("duplicate", invoice.getCancelReason());
    }

    @Test
    void refusesToCancelPaidInvoice() {
        Invoice invoice = new Invoice();
        invoice.setId(42L);
        invoice.setStatus(InvoiceStatus.PAID);
        when(invoices.findLockedById(42L)).thenReturn(Optional.of(invoice));

        BusinessException exception = assertThrows(BusinessException.class, () -> service.cancel(42L, "reason"));

        assertEquals("INVOICE_CANNOT_CANCEL", exception.getCode());
        verify(invoices, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void customerCannotReadAnotherCustomersInvoice() throws Exception {
        Invoice invoice = new Invoice();
        invoice.setId(42L);
        invoice.setCustomerId(7L);
        when(invoices.findById(42L)).thenReturn(Optional.of(invoice));
        when(customers.findById(7L)).thenReturn(Optional.of(customerWithId(7L, 70L)));
        com.warehouse.user.model.User user = new com.warehouse.user.model.User();
        user.setId(5L);
        when(users.findByEmailIgnoreCase("other@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customerWithId(8L, 5L)));

        assertThrows(ResourceNotFoundException.class,
                () -> service.getById(42L, "other@example.com", false));
    }

    @Test
    void invoiceSearchAppliesStatusCustomerKeywordMonthAndPageWindow() {
        PageRequest pageable = PageRequest.of(2, 5);
        when(invoices.searchInvoices(
                org.mockito.ArgumentMatchers.eq(7L),
                org.mockito.ArgumentMatchers.eq(InvoiceStatus.OVERDUE),
                org.mockito.ArgumentMatchers.eq(LocalDateTime.parse("2026-03-01T00:00:00")),
                org.mockito.ArgumentMatchers.eq(LocalDateTime.parse("2026-04-01T00:00:00")),
                org.mockito.ArgumentMatchers.eq("acme"),
                org.mockito.ArgumentMatchers.eq(pageable)))
                .thenReturn(Page.empty(pageable));

        var response = service.getInvoices("OVERDUE", 7L, " acme ", "2026-03", pageable);

        assertEquals(2, response.page());
        assertEquals(5, response.size());
        assertEquals(0, response.totalElements());
        assertEquals(0, response.totalPages());
        verify(invoices).searchInvoices(7L, InvoiceStatus.OVERDUE,
                LocalDateTime.parse("2026-03-01T00:00:00"),
                LocalDateTime.parse("2026-04-01T00:00:00"), "acme", pageable);
    }

    @Test
    void invoiceSearchRejectsInvalidMonthBeforeQueryingRepository() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.getInvoices(null, null, null, "2026-13", PageRequest.of(0, 10)));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        org.mockito.Mockito.verifyNoInteractions(invoices);
    }

    @Test
    void invoiceSearchRejectsPageSizeAboveApiLimit() {
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service.getInvoices(null, null, null, null, PageRequest.of(0, 101)));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        org.mockito.Mockito.verifyNoInteractions(invoices);
    }

    @Test
    void summaryMapsNullProjectionValuesToZero() {
        InvoiceSummaryProjection projection = org.mockito.Mockito.mock(InvoiceSummaryProjection.class);
        when(invoices.summarize(null)).thenReturn(projection);

        var summary = service.getSummary(null);

        assertEquals(0L, summary.totalInvoices());
        assertEquals(0L, summary.totalUnpaid());
        assertEquals(0L, summary.totalOverdue());
        assertEquals(BigDecimal.ZERO, summary.totalPaidAmount());
        assertEquals(BigDecimal.ZERO, summary.totalUnpaidAmount());
    }

    @Test
    void summaryPreservesProjectionCountsAndAmounts() {
        InvoiceSummaryProjection projection = org.mockito.Mockito.mock(InvoiceSummaryProjection.class);
        when(invoices.summarize("2026-03")).thenReturn(projection);
        when(projection.getTotalInvoices()).thenReturn(12L);
        when(projection.getTotalUnpaid()).thenReturn(4L);
        when(projection.getTotalOverdue()).thenReturn(2L);
        when(projection.getTotalPaidAmount()).thenReturn(new BigDecimal("800.00"));
        when(projection.getTotalUnpaidAmount()).thenReturn(new BigDecimal("200.00"));

        var summary = service.getSummary("2026-03");

        assertEquals(12L, summary.totalInvoices());
        assertEquals(4L, summary.totalUnpaid());
        assertEquals(2L, summary.totalOverdue());
        assertEquals(new BigDecimal("800.00"), summary.totalPaidAmount());
        assertEquals(new BigDecimal("200.00"), summary.totalUnpaidAmount());
    }

    @Test
    void invoiceSearchMapsNullCustomerAndRejectsUnknownStatus() {
        PageRequest pageable = PageRequest.of(0, 10);
        Invoice invoice = invoice(71L, 7L, InvoiceStatus.UNPAID);
        when(invoices.searchInvoices(null, null, null, null, null, pageable))
                .thenReturn(new org.springframework.data.domain.PageImpl<>(List.of(invoice), pageable, 1));
        when(customers.findById(7L)).thenReturn(Optional.empty());

        var result = service.getInvoices(" ", null, "  ", null, pageable);

        assertEquals(null, result.content().getFirst().customerName());
        assertEquals(null, result.content().getFirst().taxCode());
        assertThrows(BusinessException.class,
                () -> service.getInvoices("UNKNOWN", null, null, null, pageable));
    }

    @Test
    void createRejectsBadPeriodVatAndInvalidOutboundOwnership() throws Exception {
        Customer customer = customerWithId(7L, null);
        when(customers.findById(7L)).thenReturn(Optional.of(customer));

        assertThrows(BusinessException.class, () -> service.create(createRequest(
                null, LocalDate.of(2026, 4, 2), LocalDate.of(2026, 4, 1), new BigDecimal("10"), regularLine())));
        assertThrows(BusinessException.class, () -> service.create(createRequest(
                null, null, null, new BigDecimal("100.01"), regularLine())));

        OutboundOrder foreign = new OutboundOrder();
        foreign.setCustomerId(8L);

        assertThrows(BusinessException.class, () -> service.create(createRequest(
                11L, null, null, null, regularLine())));

        assertThrows(BusinessException.class, () -> service.create(createRequest(
                12L, null, null, null, regularLine())));
        verify(invoices, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void createRejectsCustomerThatDoesNotExist() {
        when(customers.findById(7L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.create(createRequest(null, null, null, null, regularLine())));
        verify(invoices, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void tariffMustBeActiveAndPriceOverrideNeedsReason() throws Exception {
        when(customers.findById(7L)).thenReturn(Optional.of(customerWithId(7L, null)));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class)))
                .thenReturn(List.of(), List.of(Map.of("unit_price", new BigDecimal("10.00"),
                        "code", "STORAGE", "name", "Storage", "unit", "month")));

        assertThrows(BusinessException.class, () -> service.create(createRequest(
                null, null, null, null, new InvoiceLineRequest("Storage", BigDecimal.ONE, "month",
                        new BigDecimal("10.00"), 4L, null))));
        assertThrows(BusinessException.class, () -> service.create(createRequest(
                null, null, null, null, new InvoiceLineRequest("Storage", BigDecimal.ONE, "month",
                        new BigDecimal("12.00"), 4L, "  "))));
        verify(invoices, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void invoiceCannotUseAPriceRestrictedToAnotherCustomerPackage() throws Exception {
        Customer customer = customerWithId(7L, null);
        customer.setServicePackage(com.warehouse.common.enums.ServicePackage.STANDARD);
        when(customers.findById(7L)).thenReturn(Optional.of(customer));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class)))
                .thenReturn(List.of(Map.of("unit_price", new BigDecimal("10.00"), "service_package", "PRO")));

        assertThrows(BusinessException.class, () -> service.create(createRequest(
                null, null, null, null, new InvoiceLineRequest("Storage", BigDecimal.ONE, "month",
                        new BigDecimal("10.00"), 4L, null))));
        verify(invoices, org.mockito.Mockito.never()).save(any());
    }

    @Test
    void createsTariffSnapshotAndAuditsAuthorizedPriceOverride() throws Exception {
        Customer customer = customerWithId(7L, 70L);
        OutboundOrder order = new OutboundOrder();
        order.setCustomerId(7L);
        when(customers.findById(7L)).thenReturn(Optional.of(customer));

        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(Long.class),
                org.mockito.ArgumentMatchers.eq("admin@example.com"))).thenReturn(3L);
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class)))
                .thenReturn(List.of(Map.of("unit_price", new BigDecimal("10.00"), "code", "STORAGE",
                        "name", "Monthly storage", "unit", "month")));
        when(invoices.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice saved = invocation.getArgument(0);
            saved.setId(42L);
            return saved;
        });
        InvoiceLineRequest line = new InvoiceLineRequest("User text", new BigDecimal("2"), "month",
                new BigDecimal("12.00"), 4L, "Approved adjustment");

        InvoiceDetailResponse response = service.create(createRequest(null, null,
                null, null, line), "admin@example.com");

        assertEquals(new BigDecimal("24.00"), response.amount());
        assertEquals("Monthly storage", response.items().getFirst().description());
        assertEquals("STORAGE", response.items().getFirst().tariffCode());
        assertEquals("Monthly storage", response.items().getFirst().tariffName());
        ArgumentCaptor<Iterable<InvoiceItem>> itemCaptor = ArgumentCaptor.forClass(Iterable.class);
        verify(items).saveAll(itemCaptor.capture());
        InvoiceItem savedItem = itemCaptor.getValue().iterator().next();
        assertEquals("Approved adjustment", savedItem.getPriceOverrideReason());
        assertEquals(3L, savedItem.getPriceOverrideBy());
        verify(jdbc).update(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class));
    }

    @Test
    void matchingTariffPriceDoesNotRequireOverrideAudit() throws Exception {
        when(customers.findById(7L)).thenReturn(Optional.of(customerWithId(7L, null)));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any(Object[].class)))
                .thenReturn(List.of(Map.of("unit_price", new BigDecimal("10.00"), "code", "STORAGE",
                        "name", "Storage", "unit", "month")));
        when(invoices.save(any(Invoice.class))).thenAnswer(invocation -> {
            Invoice saved = invocation.getArgument(0);
            saved.setId(43L);
            return saved;
        });

        InvoiceDetailResponse response = service.create(createRequest(null, null, null, null,
                new InvoiceLineRequest("ignored", BigDecimal.ONE, "ignored", new BigDecimal("10.00"), 4L, null)));

        assertEquals(new BigDecimal("10.00"), response.amount());
        assertEquals("Storage", response.items().getFirst().description());
        assertEquals(4L, response.items().getFirst().tariffId());
        ArgumentCaptor<Iterable<InvoiceItem>> itemCaptor = ArgumentCaptor.forClass(Iterable.class);
        verify(items).saveAll(itemCaptor.capture());
        assertEquals(null, itemCaptor.getValue().iterator().next().getPriceOverrideReason());
        assertEquals(null, itemCaptor.getValue().iterator().next().getPriceOverrideBy());
    }

    @Test
    void customerInvoiceMethodsRejectMissingAccountOrProfileAndReturnNullWhenNoCurrentInvoice() throws Exception {
        assertThrows(BusinessException.class, () -> service.getMyInvoices("missing@example.com", null, null,
                PageRequest.of(0, 10)));
        User user = new User();
        user.setId(5L);
        when(users.findByEmailIgnoreCase("profile-missing@example.com")).thenReturn(Optional.of(user));
        assertThrows(ResourceNotFoundException.class, () -> service.getCurrentInvoice("profile-missing@example.com"));

        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customerWithId(7L, 5L)));
        when(invoices.findByCustomerIdAndStatusInAndDueDateIsNotNullOrderByDueDateAsc(7L,
                List.of(InvoiceStatus.UNPAID, InvoiceStatus.OVERDUE))).thenReturn(List.of());

        assertEquals(null, service.getCurrentInvoice("owner@example.com"));
    }

    @Test
    void customerCanListInvoicesAndCurrentInvoiceReportsDueDateDistance() throws Exception {
        User user = new User();
        user.setId(5L);
        Customer customer = customerWithId(7L, 5L);
        Invoice invoice = invoice(72L, 7L, InvoiceStatus.OVERDUE);
        invoice.setDueDate(java.time.LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(3));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(invoices.searchInvoices(7L, InvoiceStatus.UNPAID, null, null, "storage", PageRequest.of(0, 10)))
                .thenReturn(org.springframework.data.domain.Page.empty(PageRequest.of(0, 10)));
        when(invoices.findByCustomerIdAndStatusInAndDueDateIsNotNullOrderByDueDateAsc(7L,
                List.of(InvoiceStatus.UNPAID, InvoiceStatus.OVERDUE))).thenReturn(List.of(invoice));
        when(customers.findById(7L)).thenReturn(Optional.of(customer));

        assertEquals(0, service.getMyInvoices("owner@example.com", "UNPAID", " storage ", PageRequest.of(0, 10))
                .totalElements());
        var current = service.getCurrentInvoice("owner@example.com");
        assertEquals(3L, current.daysLeft());
        assertEquals(new BigDecimal("110.00"), current.amountDue());
    }

    @Test
    void administratorReadsInvoiceItemsAndPaymentDetails() throws Exception {
        Invoice invoice = invoice(42L, 7L, InvoiceStatus.PAID);
        Customer customer = customerWithId(7L, 70L);
        customer.setBusinessName("Acme");
        InvoiceItem item = new InvoiceItem();
        item.setId(3L);
        item.setDescription("Storage");
        item.setQuantity(BigDecimal.ONE);
        item.setUnit("month");
        item.setUnitPrice(new BigDecimal("100.00"));
        item.setLineAmount(new BigDecimal("100.00"));
        Payment payment = new Payment();
        payment.setId(9L);
        payment.setPaymentMethod(PaymentMethod.VNPAY);
        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setAmount(new BigDecimal("110.00"));
        when(invoices.findById(42L)).thenReturn(Optional.of(invoice));
        when(customers.findById(7L)).thenReturn(Optional.of(customer));
        when(items.findByInvoiceIdOrderById(42L)).thenReturn(List.of(item));
        when(payments.findByInvoiceIdOrderByIdDesc(42L)).thenReturn(List.of(payment));

        InvoiceDetailResponse response = service.getById(42L, "admin@example.com", true);

        assertEquals("Acme", response.customerName());
        assertEquals("Storage", response.items().getFirst().description());
        assertEquals(PaymentMethod.VNPAY, response.payments().getFirst().paymentMethod());
    }

    @Test
    void customerCanReadOwnInvoiceAndMissingCustomerIsNotFound() throws Exception {
        Invoice invoice = invoice(42L, 7L, InvoiceStatus.UNPAID);
        Customer owner = customerWithId(7L, 5L);
        User user = new User();
        user.setId(5L);
        when(invoices.findById(42L)).thenReturn(Optional.of(invoice));
        when(customers.findById(7L)).thenReturn(Optional.of(owner));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(owner));
        when(items.findByInvoiceIdOrderById(42L)).thenReturn(List.of());
        when(payments.findByInvoiceIdOrderByIdDesc(42L)).thenReturn(List.of());

        assertEquals(42L, service.getById(42L, "owner@example.com", false).id());

        when(invoices.findById(43L)).thenReturn(Optional.of(invoice(43L, 7L, InvoiceStatus.UNPAID)));
        when(customers.findById(7L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.getById(43L, "admin@example.com", true));
        when(invoices.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.getById(404L, "admin@example.com", true));
    }

    @Test
    void cancelRejectsSuccessfulCodPaymentAndInvalidInvoiceStateAndHandlesBlankReason() {
        Invoice invoice = invoice(42L, 7L, InvoiceStatus.OVERDUE);
        when(invoices.findLockedById(42L)).thenReturn(Optional.of(invoice));
        when(payments.existsByInvoiceIdAndPaymentMethodAndStatus(42L, PaymentMethod.VNPAY, PaymentStatus.SUCCESS))
                .thenReturn(false);
        when(payments.existsByInvoiceIdAndPaymentMethodAndStatus(42L, PaymentMethod.COD, PaymentStatus.SUCCESS))
                .thenReturn(true);

        assertThrows(BusinessException.class, () -> service.cancel(42L, "paid"));

        when(payments.existsByInvoiceIdAndPaymentMethodAndStatus(42L, PaymentMethod.COD, PaymentStatus.SUCCESS))
                .thenReturn(false);
        when(customers.findById(7L)).thenReturn(Optional.empty());
        when(items.findByInvoiceIdOrderById(42L)).thenReturn(List.of());
        when(payments.findByInvoiceIdOrderByIdDesc(42L)).thenReturn(List.of());
        when(invoices.save(invoice)).thenReturn(invoice);
        assertEquals(InvoiceStatus.CANCELLED, service.cancel(42L, "   ").status());
        assertEquals(null, invoice.getCancelReason());

        invoice.setStatus(InvoiceStatus.CANCELLED);
        assertThrows(BusinessException.class, () -> service.cancel(42L, "again"));
    }

    @Test
    void cancelRejectsSuccessfulVnpayAndMissingInvoice() {
        Invoice invoice = invoice(42L, 7L, InvoiceStatus.UNPAID);
        when(invoices.findLockedById(42L)).thenReturn(Optional.of(invoice));
        when(payments.existsByInvoiceIdAndPaymentMethodAndStatus(42L, PaymentMethod.VNPAY, PaymentStatus.SUCCESS))
                .thenReturn(true);

        assertThrows(BusinessException.class, () -> service.cancel(42L, "paid"));
        assertThrows(ResourceNotFoundException.class, () -> service.cancel(404L, "missing"));
    }

    @Test
    void sendEmailRequiresExistingInvoiceAndDelegatesToEmailService() {
        when(invoices.findById(42L)).thenReturn(Optional.of(new Invoice()));

        service.sendEmail(42L, "admin@example.com");

        verify(emailService).sendInvoiceEmail(42L, "admin@example.com");
        when(invoices.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service.sendEmail(404L, "admin@example.com"));
    }

    @Test
    void currentInvoiceUsesTheNearestDueEligibleInvoice() throws Exception {
        Customer customer = customerWithId(8L, 5L);
        User user = new User();
        user.setId(5L);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        Invoice nearest = new Invoice();
        nearest.setId(52L);
        nearest.setInvoiceCode("INV-NEAR");
        nearest.setCustomerId(8L);
        nearest.setDueDate(today.plusDays(2));
        nearest.setStatus(InvoiceStatus.UNPAID);
        nearest.setTotalAmount(new BigDecimal("120.00"));
        Invoice later = new Invoice();
        later.setId(53L);
        later.setCustomerId(8L);
        later.setDueDate(today.plusDays(10));
        later.setStatus(InvoiceStatus.OVERDUE);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(customers.findById(8L)).thenReturn(Optional.of(customer));
        when(invoices.findByCustomerIdAndStatusInAndDueDateIsNotNullOrderByDueDateAsc(8L,
                List.of(InvoiceStatus.UNPAID, InvoiceStatus.OVERDUE))).thenReturn(List.of(nearest, later));

        var result = service.getCurrentInvoice("owner@example.com");

        assertEquals(52L, result.invoice().id().longValue());
        assertEquals(2L, result.daysLeft().longValue());
        assertEquals(new BigDecimal("120.00"), result.amountDue());
    }

    private CreateInvoiceRequest createRequest(Long orderId, java.time.LocalDate start, java.time.LocalDate end,
            BigDecimal vatRate, InvoiceLineRequest... lines) {
        return new CreateInvoiceRequest(7L, orderId, "Storage service", start, end,
                java.time.LocalDate.of(2026, 5, 1), vatRate, List.of(lines));
    }

    private InvoiceLineRequest regularLine() {
        return new InvoiceLineRequest("Storage", BigDecimal.ONE, "month", new BigDecimal("10.00"));
    }

    private Invoice invoice(Long id, Long customerId, InvoiceStatus status) {
        Invoice invoice = new Invoice();
        invoice.setId(id);
        invoice.setCustomerId(customerId);
        invoice.setInvoiceCode("INV-" + id);
        invoice.setDescription("Storage");
        invoice.setAmount(new BigDecimal("100.00"));
        invoice.setVatRate(new BigDecimal("10.00"));
        invoice.setVatAmount(new BigDecimal("10.00"));
        invoice.setTotalAmount(new BigDecimal("110.00"));
        invoice.setStatus(status);
        return invoice;
    }

    private Customer customerWithId(Long id, Long userId) throws Exception {
        Customer customer = new Customer();
        Field idField = Customer.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(customer, id);
        customer.setUserId(userId);
        return customer;
    }

    private void setId(Object entity, Long id) throws Exception {
        Field idField = entity.getClass().getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(entity, id);
    }
}
