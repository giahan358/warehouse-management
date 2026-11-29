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
import com.warehouse.invoice.model.InvoiceItem;
import com.warehouse.invoice.repository.InvoiceItemRepository;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.outbound.repository.OutboundOrderRepository;
import com.warehouse.payment.repository.PaymentRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class InvoiceServiceImplTest {
    @Mock private InvoiceRepository invoices;
    @Mock private InvoiceItemRepository items;
    @Mock private PaymentRepository payments;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;
    @Mock private OutboundOrderRepository orders;
    @Mock private EmailService emailService;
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
        when(invoices.findByCustomerIdAndStatusInAndDueDateIsNotNullOrderByDueDateAsc(8L,
                List.of(InvoiceStatus.UNPAID, InvoiceStatus.OVERDUE))).thenReturn(List.of(nearest, later));

        var result = service.getCurrentInvoice("owner@example.com");

        assertEquals(52L, result.invoice().id().longValue());
        assertEquals(2L, result.daysLeft().longValue());
        assertEquals(new BigDecimal("120.00"), result.amountDue());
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
