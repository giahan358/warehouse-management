package com.warehouse.payment.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.common.enums.CodStatus;
import com.warehouse.common.enums.OutboundStatus;
import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.enums.PaymentStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.exception.ResourceNotFoundException;
import com.warehouse.customer.model.Customer;
import com.warehouse.invoice.model.Invoice;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.outbound.repository.OutboundOrderRepository;
import com.warehouse.outbound.model.OutboundOrder;
import com.warehouse.outbound.repository.CodSummaryProjection;
import com.warehouse.payment.model.Payment;
import com.warehouse.payment.repository.PaymentRepository;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.user.model.User;
import java.math.BigDecimal;
import java.lang.reflect.Field;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Optional;
import java.util.List;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {
    private static final String SECRET = "test-hash-secret";
    private static final String TXN_REF = "WH-TEST-1";

    @Mock private PaymentRepository payments;
    @Mock private InvoiceRepository invoices;
    @Mock private OutboundOrderRepository orders;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;
    @Mock private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @Test
    void paymentSearchMapsInvoiceInformationAndValidatesFilters() {
        Payment payment = pendingPayment();
        payment.setId(3L);
        payment.setTransactionRef("COD-OUT-21");
        when(payments.searchPayments(PaymentMethod.VNPAY, PaymentStatus.PENDING, 9L,
                LocalDate.of(2026, 1, 1).atStartOfDay(), LocalDate.of(2026, 1, 3).atStartOfDay(), null,
                PageRequest.of(0, 10))).thenReturn(new PageImpl<>(List.of(payment), PageRequest.of(0, 10), 1));
        when(invoices.findById(9L)).thenReturn(Optional.of(unpaidInvoice()));

        var page = service().getPayments(" vnpay ", "pending", 9L,
                LocalDate.of(2026, 1, 1), LocalDate.of(2026, 1, 2), PageRequest.of(0, 10));

        assertEquals(1, page.totalElements());
        assertEquals("INV-9", page.content().getFirst().invoiceCode());
        assertEquals("COD-OUT-21", page.content().getFirst().transactionRef());
        assertThrows(BusinessException.class, () -> service().getPayments("BAD", null, null,
                null, null, PageRequest.of(0, 10)));
        assertThrows(BusinessException.class, () -> service().getPayments(null, null, null,
                LocalDate.of(2026, 1, 2), LocalDate.of(2026, 1, 1), PageRequest.of(0, 10)));
        assertThrows(BusinessException.class, () -> service().getPayments(null, null, null,
                null, null, PageRequest.of(0, 101)));
    }


    @Test
    void customerCanReadOwnedPaymentAndMissingAccountIsUnauthenticated() throws Exception {
        Payment payment = pendingPayment();
        payment.setId(3L);
        Invoice invoice = unpaidInvoice();
        invoice.setCustomerId(4L);
        User user = new User();
        user.setId(5L);
        Customer customer = customerWithId(4L, 5L);
        when(payments.findLockedById(3L)).thenReturn(Optional.of(payment));
        when(invoices.findById(9L)).thenReturn(Optional.of(invoice));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));

        assertEquals(PaymentStatus.PENDING, service().getPayment(3L, "owner@example.com", false).status());
        when(users.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        assertEquals("UNAUTHENTICATED", assertThrows(BusinessException.class,
                () -> service().getPayment(3L, "missing@example.com", false)).getCode());
    }

    @Test
    void codOrderListingCalculatesOffsetsAndCustomerListingIsScoped() throws Exception {
        OutboundOrder order = codOrder();
        when(orders.searchCodOrders(4L, CodStatus.COLLECTED, null, null, PageRequest.of(0, 10)))
                .thenReturn(new PageImpl<>(List.of(order), PageRequest.of(0, 10), 1));
        when(customers.findById(4L)).thenReturn(Optional.of(new Customer() {{ setBusinessName("Acme"); }}));
        when(payments.sumByTransactionRefAndPaymentMethodAndStatus("COD-OUT-21", PaymentMethod.COD,
                PaymentStatus.SUCCESS)).thenReturn(new BigDecimal("125.00"));
        User user = new User();
        user.setId(5L);
        Customer profile = customerWithId(4L, 5L);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(profile));

        var page = service().getMyCodOrders("owner@example.com", "COLLECTED", PageRequest.of(0, 10));

        assertEquals(1, page.totalElements());
        assertEquals("Acme", page.content().getFirst().customerName());
        assertEquals(new BigDecimal("125.00"), page.content().getFirst().offsetTotal());
        assertEquals(new BigDecimal("375.00"), page.content().getFirst().remainingAmount());
        assertThrows(BusinessException.class, () -> service().getCodOrders("INVALID", null, null,
                null, PageRequest.of(0, 10)));
        assertThrows(BusinessException.class, () -> service().getCodOrders(null, null, null,
                null, PageRequest.of(0, 101)));
    }

    @Test
    void codSummaryTreatsNullProjectionValuesAsZero() {
        CodSummaryProjection summary = org.mockito.Mockito.mock(CodSummaryProjection.class);
        when(orders.summarizeCod()).thenReturn(summary);

        var result = service().getCodSummary();

        assertEquals(0L, result.pendingCount());
        assertEquals(BigDecimal.ZERO, result.pendingAmount());
        assertEquals(BigDecimal.ZERO, result.collectedAmount());
        assertEquals(BigDecimal.ZERO, result.confirmedAmount());
        assertEquals(BigDecimal.ZERO, result.returnedAmount());
    }

    @Test
    void codStatusUpdateRejectsInvalidTransitionsAndReturnsAlreadyAppliedTransition() {
        assertEquals("INVALID_REQUEST", assertThrows(BusinessException.class,
                () -> service().updateCodStatus(21L, CodStatus.PENDING_RECONCILE)).getCode());
        OutboundOrder delivered = codOrder();
        delivered.setCodStatus(CodStatus.COLLECTED);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(delivered));
        when(customers.findById(4L)).thenReturn(Optional.empty());
        when(payments.sumByTransactionRefAndPaymentMethodAndStatus("COD-OUT-21", PaymentMethod.COD,
                PaymentStatus.SUCCESS)).thenReturn(null);

        var response = service().updateCodStatus(21L, CodStatus.COLLECTED);

        assertEquals(CodStatus.COLLECTED, response.codStatus());
        assertEquals(BigDecimal.ZERO, response.offsetTotal());
        verify(orders, never()).save(delivered);
    }

    @Test
    void rejectsInvalidIpnSignatureWithoutChangingPayment() {
        PaymentServiceImpl service = service();

        var response = service.processVnpayIpn(Map.of("vnp_TxnRef", TXN_REF, "vnp_SecureHash", "bad"));

        assertEquals("97", response.RspCode());
        verify(payments, never()).findByVnpTxnRef(TXN_REF);
    }

    @Test
    void createsVnpayLinkUsingServerSideInvoiceTotalForItsOwner() throws Exception {
        Invoice invoice = unpaidInvoice();
        invoice.setCustomerId(4L);
        invoice.setTotalAmount(new BigDecimal("125.50"));
        User account = new User();
        account.setId(5L);
        Customer customer = new Customer();
        customer.setUserId(5L);
        Field customerId = Customer.class.getDeclaredField("id");
        customerId.setAccessible(true);
        customerId.set(customer, 4L);
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(invoice));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));

        var response = service().createVnpayPayment(9L, "owner@example.com");

        org.junit.jupiter.api.Assertions.assertTrue(response.paymentUrl().startsWith(
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html?"));
        org.junit.jupiter.api.Assertions.assertTrue(response.paymentUrl().contains("vnp_Amount=12550"));
        org.mockito.ArgumentCaptor<Payment> paymentCaptor = org.mockito.ArgumentCaptor.forClass(Payment.class);
        verify(payments).save(paymentCaptor.capture());
        assertEquals(new BigDecimal("125.50"), paymentCaptor.getValue().getAmount());
        assertEquals(PaymentStatus.PENDING, paymentCaptor.getValue().getStatus());
    }

    @Test
    void missingVnpayConfigurationReturnsControlledServiceError() {
        PaymentServiceImpl unconfigured = new PaymentServiceImpl(payments, invoices, orders, customers, users, eventPublisher,
                "", "", "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "",
                "http://localhost:5173", false, "test");

        BusinessException exception = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> unconfigured.createVnpayPayment(9L, "owner@example.com"));

        assertEquals("VNPAY_NOT_CONFIGURED", exception.getCode());
        verify(invoices, never()).findLockedById(9L);
    }

    @Test
    void vnpayCreationRejectsMissingInvoiceAndInvoiceThatCannotBePaid() throws Exception {
        User user = new User();
        user.setId(5L);
        Customer customer = customerWithId(4L, 5L);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(invoices.findLockedById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class, () -> service().createVnpayPayment(404L, "owner@example.com"));

        Invoice alreadyPaid = unpaidInvoice();
        alreadyPaid.setStatus(InvoiceStatus.PAID);
        alreadyPaid.setCustomerId(4L);
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(alreadyPaid));
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service().createVnpayPayment(9L, "owner@example.com"));
        assertEquals("INVOICE_ALREADY_PAID", exception.getCode());
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void customerCannotCreateVnpayPaymentForAnotherCustomersInvoice() throws Exception {
        Invoice invoice = unpaidInvoice();
        invoice.setCustomerId(9L);
        User account = new User();
        account.setId(5L);
        Customer customer = new Customer();
        customer.setUserId(5L);
        Field customerId = Customer.class.getDeclaredField("id");
        customerId.setAccessible(true);
        customerId.set(customer, 4L);
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(invoice));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));

        assertThrows(ResourceNotFoundException.class,
                () -> service().createVnpayPayment(9L, "owner@example.com"));
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void validSuccessfulIpnConfirmsInvoiceAndIsIdempotent() throws Exception {
        Payment payment = new Payment();
        payment.setInvoiceId(9L);
        payment.setVnpTxnRef(TXN_REF);
        payment.setAmount(new BigDecimal("125.50"));
        payment.setStatus(PaymentStatus.PENDING);
        Invoice invoice = new Invoice();
        invoice.setId(9L);
        invoice.setInvoiceCode("INV-9");
        invoice.setStatus(InvoiceStatus.UNPAID);
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(payments.findLockedByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(invoice));
        PaymentServiceImpl service = service();

        var response = service.processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00",
                "vnp_TransactionNo", "987654", "vnp_BankCode", "NCB")));

        assertEquals("00", response.RspCode());
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        assertEquals("987654", payment.getVnpTransactionNo());
        verify(payments).save(payment);
        verify(invoices).save(invoice);

        var duplicate = service.processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));
        assertEquals("00", duplicate.RspCode());
        verify(payments, org.mockito.Mockito.times(1)).save(payment);
        verify(eventPublisher, org.mockito.Mockito.times(1)).publishEvent(new InvoicePaidEvent(invoice.getId()));
    }

    @Test
    void successfulIpnCannotConfirmInvoiceAlreadyPaidByCod() throws Exception {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        invoice.setStatus(InvoiceStatus.PAID);
        stubPendingPayment(payment, invoice);

        var response = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));

        assertEquals("02", response.RspCode());
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        verify(payments, never()).save(payment);
        verify(invoices, never()).save(invoice);
    }

    @Test
    void returnRedirectReportsPendingWithoutConfirmingPayment() throws Exception {
        Payment payment = new Payment();
        payment.setId(7L);
        payment.setStatus(PaymentStatus.PENDING);
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        PaymentServiceImpl service = service();

        String redirect = service.getVnpayReturnResult(signed(Map.of("vnp_TxnRef", TXN_REF)));

        assertEquals("http://localhost:5173/customer/invoices?paymentResult=pending&paymentId=7", redirect);
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        verify(payments, never()).save(payment);
    }

    @Test
    void developmentReturnUsesSignedIpnFallbackToConfirmPendingPayment() throws Exception {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(payments.findLockedByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(invoice));
        PaymentServiceImpl developmentService = new PaymentServiceImpl(payments, invoices, orders, customers, users, eventPublisher,
                "TMN", SECRET, "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "http://localhost:8080/ipn",
                "http://localhost:5173", false, "development");

        String result = developmentService.getVnpayReturnResult(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));

        assertEquals("http://localhost:5173/customer/invoices?paymentResult=success", result);
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        verify(payments).save(payment);
    }

    @Test
    void unsuccessfulVnpayResponseFailsPaymentWithoutPayingInvoice() throws Exception {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        stubPendingPayment(payment, invoice);

        var response = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "24")));

        assertEquals("00", response.RspCode());
        assertEquals(PaymentStatus.FAILED, payment.getStatus());
        assertEquals(InvoiceStatus.UNPAID, invoice.getStatus());
        verify(invoices, never()).save(invoice);
        verify(payments).save(payment);
    }

    @Test
    void rejectsSignedIpnWithIncorrectAmountWithoutChangingState() throws Exception {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        stubPendingPayment(payment, invoice);

        var response = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "1", "vnp_ResponseCode", "00")));

        assertEquals("04", response.RspCode());
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        assertEquals(InvoiceStatus.UNPAID, invoice.getStatus());
        verify(payments, never()).save(payment);
        verify(invoices, never()).save(invoice);
    }

    @Test
    void signedIpnReturnsNotFoundForUnknownOrNoLongerLockedTransaction() throws Exception {
        var unknown = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));
        assertEquals("01", unknown.RspCode());

        Payment snapshot = pendingPayment();
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(snapshot));
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(unpaidInvoice()));
        when(payments.findLockedByVnpTxnRef(TXN_REF)).thenReturn(Optional.empty());
        var unlocked = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));
        assertEquals("01", unlocked.RspCode());
    }

    @Test
    void malformedAmountAndCancelledInvoiceAreRejectedWithoutUpdatingPayment() throws Exception {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        stubPendingPayment(payment, invoice);

        var malformed = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "not-a-number", "vnp_ResponseCode", "00")));
        assertEquals("04", malformed.RspCode());

        invoice.setStatus(InvoiceStatus.CANCELLED);
        var cancelled = service().processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));
        assertEquals("02", cancelled.RspCode());
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        verify(payments, never()).save(payment);
    }

    @Test
    void ipnIsIdempotentForFailedAndAlreadySuccessfulPayments() throws Exception {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        stubPendingPayment(payment, invoice);
        PaymentServiceImpl service = service();

        payment.setStatus(PaymentStatus.FAILED);
        var failedDuplicate = service.processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));
        assertEquals("02", failedDuplicate.RspCode());
        payment.setStatus(PaymentStatus.SUCCESS);
        var successDuplicate = service.processVnpayIpn(signed(Map.of(
                "vnp_TxnRef", TXN_REF, "vnp_Amount", "12550", "vnp_ResponseCode", "00")));
        assertEquals("00", successDuplicate.RspCode());
        verify(payments, never()).save(payment);
    }


    @Test
    void mockIpnIsUnavailableOutsideDevelopmentConfiguration() {
        BusinessException exception = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service().processMockIpn(TXN_REF, "00", new BigDecimal("125.50")));

        assertEquals("RESOURCE_NOT_FOUND", exception.getCode());
        verify(payments, never()).findLockedByVnpTxnRef(TXN_REF);
    }

    @Test
    void enabledDevelopmentMockIpnRunsTheSameSignedCallbackFlow() {
        Payment payment = pendingPayment();
        Invoice invoice = unpaidInvoice();
        when(payments.findLockedByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(invoice));
        PaymentServiceImpl developmentService = new PaymentServiceImpl(payments, invoices, orders, customers, users, eventPublisher,
                "TMN", SECRET, "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "http://localhost:8080/ipn",
                "http://localhost:5173", true, "development");

        var response = developmentService.processMockIpn(TXN_REF, "00", new BigDecimal("125.50"));

        assertEquals("00", response.RspCode());
        assertEquals(PaymentStatus.SUCCESS, payment.getStatus());
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        verify(payments).save(payment);
        verify(invoices).save(invoice);
    }

    @Test
    void developmentMockIpnRejectsMissingTransaction() {
        PaymentServiceImpl developmentService = new PaymentServiceImpl(payments, invoices, orders, customers, users, eventPublisher,
                "TMN", SECRET, "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "http://localhost:8080/ipn",
                "http://localhost:5173", true, "dev");
        when(payments.findLockedByVnpTxnRef("missing")).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> developmentService.processMockIpn("missing", "00", new BigDecimal("10.00")));
    }

    @Test
    void codConfirmationMarksEligibleInvoicePaidAndCreatesCodPayment() {
        OutboundOrder order = codOrder();
        Invoice invoice = new Invoice();
        invoice.setId(77L);
        invoice.setCustomerId(4L);
        invoice.setInvoiceCode("INV-77");
        invoice.setTotalAmount(new BigDecimal("200.00"));
        invoice.setStatus(InvoiceStatus.UNPAID);
        Payment pendingVnpay = pendingPayment();
        pendingVnpay.setInvoiceId(77L);
        com.warehouse.user.model.User admin = new com.warehouse.user.model.User();
        admin.setId(3L);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(users.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoices.findLockedById(77L)).thenReturn(Optional.of(invoice));
        when(payments.existsByInvoiceIdAndStatus(77L, PaymentStatus.SUCCESS)).thenReturn(false);
        when(payments.findLockedByInvoiceIdAndPaymentMethodAndStatus(77L, PaymentMethod.VNPAY, PaymentStatus.PENDING))
                .thenReturn(List.of(pendingVnpay));
        PaymentServiceImpl service = service();

        var response = service.confirmCodOrder(21L, List.of(77L), "admin@example.com");

        assertEquals(new BigDecimal("200.00"), response.offsetTotal());
        assertEquals(new BigDecimal("300.00"), response.remainingAmount());
        assertEquals(CodStatus.CONFIRMED, response.codStatus());
        assertEquals(InvoiceStatus.PAID, invoice.getStatus());
        assertEquals(CodStatus.CONFIRMED, order.getCodStatus());
        assertEquals(PaymentStatus.FAILED, pendingVnpay.getStatus());
        verify(payments).save(org.mockito.ArgumentMatchers.argThat(payment ->
                payment.getInvoiceId().equals(77L)
                        && payment.getPaymentMethod() == PaymentMethod.COD
                        && payment.getStatus() == PaymentStatus.SUCCESS
                        && payment.getAmount().equals(new BigDecimal("200.00"))));
        verify(invoices).saveAll(List.of(invoice));
        verify(orders).save(order);
    }

    @Test
    void recordingCollectedCodRequiresDeliveredOrderAndIsIdempotent() {
        OutboundOrder order = codOrder();
        order.setCodStatus(CodStatus.PENDING_RECONCILE);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orders.save(order)).thenReturn(order);
        when(customers.findById(4L)).thenReturn(Optional.of(new com.warehouse.customer.model.Customer()));
        when(payments.sumByTransactionRefAndPaymentMethodAndStatus(
                "COD-OUT-21", PaymentMethod.COD, PaymentStatus.SUCCESS)).thenReturn(BigDecimal.ZERO);

        service().updateCodStatus(21L, CodStatus.COLLECTED);
        service().updateCodStatus(21L, CodStatus.COLLECTED);

        assertEquals(CodStatus.COLLECTED, order.getCodStatus());
        verify(orders, org.mockito.Mockito.times(1)).save(order);
    }

    @Test
    void codCannotBeMarkedCollectedBeforeDelivery() {
        OutboundOrder order = codOrder();
        order.setStatus(OutboundStatus.IN_DELIVERY);
        order.setCodStatus(CodStatus.PENDING_RECONCILE);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service().updateCodStatus(21L, CodStatus.COLLECTED));

        assertEquals("COD_INVALID_STATUS", exception.getCode());
        assertEquals(CodStatus.PENDING_RECONCILE, order.getCodStatus());
        verify(orders, never()).save(order);
    }

    @Test
    void codCannotBeConfirmedBeforeDeliveredAndCollected() {
        OutboundOrder order = codOrder();
        order.setStatus(OutboundStatus.IN_DELIVERY);
        order.setCodStatus(CodStatus.PENDING_RECONCILE);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service().confirmCodOrder(21L, null, "admin@example.com"));

        assertEquals("COD_INVALID_STATUS", exception.getCode());
        verify(users, never()).findByEmailIgnoreCase("admin@example.com");
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
        verify(orders, never()).save(order);
    }

    @Test
    void collectedCodCanBeMarkedReturnedOnlyForReturnedShipment() {
        OutboundOrder order = codOrder();
        order.setStatus(OutboundStatus.RETURNED);
        order.setCodStatus(CodStatus.PENDING_RECONCILE);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(orders.save(order)).thenReturn(order);
        when(customers.findById(4L)).thenReturn(Optional.empty());
        when(payments.sumByTransactionRefAndPaymentMethodAndStatus("COD-OUT-21", PaymentMethod.COD,
                PaymentStatus.SUCCESS)).thenReturn(BigDecimal.ZERO);

        var response = service().updateCodStatus(21L, CodStatus.RETURNED);

        assertEquals(CodStatus.RETURNED, response.codStatus());
        verify(orders).save(order);
    }

    @Test
    void rejectsCodOffsetThatExceedsCollectedAmount() {
        OutboundOrder order = codOrder();
        Invoice invoice = new Invoice();
        invoice.setId(77L);
        invoice.setCustomerId(4L);
        invoice.setTotalAmount(new BigDecimal("500.01"));
        invoice.setStatus(InvoiceStatus.UNPAID);
        com.warehouse.user.model.User admin = new com.warehouse.user.model.User();
        admin.setId(3L);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(users.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoices.findLockedById(77L)).thenReturn(Optional.of(invoice));
        when(payments.existsByInvoiceIdAndStatus(77L, PaymentStatus.SUCCESS)).thenReturn(false);

        BusinessException exception = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service().confirmCodOrder(21L, List.of(77L), "admin@example.com"));

        assertEquals("COD_OFFSET_EXCEEDED", exception.getCode());
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
        verify(orders, never()).save(order);
    }

    @Test
    void codConfirmationWithoutOffsetsLeavesFullAmountForSettlement() {
        OutboundOrder order = codOrder();
        com.warehouse.user.model.User admin = new com.warehouse.user.model.User();
        admin.setId(3L);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(users.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));
        when(orders.save(order)).thenReturn(order);

        var response = service().confirmCodOrder(21L, null, "admin@example.com");

        assertEquals(BigDecimal.ZERO, response.offsetTotal());
        assertEquals(new BigDecimal("500.00"), response.remainingAmount());
        assertEquals(CodStatus.CONFIRMED, response.codStatus());
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void duplicateInvoiceIdsAreRejectedInCodOffsetRequest() {
        OutboundOrder order = codOrder();
        com.warehouse.user.model.User admin = new com.warehouse.user.model.User();
        admin.setId(3L);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(users.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));

        BusinessException exception = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service().confirmCodOrder(21L, List.of(77L, 77L), "admin@example.com"));

        assertEquals("INVALID_REQUEST", exception.getCode());
        verify(invoices, never()).findLockedById(77L);
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void codOffsetRequiresSameCustomerAndAnEligibleUnpaidInvoice() {
        OutboundOrder order = codOrder();
        User admin = new User();
        admin.setId(3L);
        Invoice foreignInvoice = new Invoice();
        foreignInvoice.setId(77L);
        foreignInvoice.setCustomerId(55L);
        foreignInvoice.setTotalAmount(new BigDecimal("100.00"));
        foreignInvoice.setStatus(InvoiceStatus.UNPAID);
        when(orders.findLockedById(21L)).thenReturn(Optional.of(order));
        when(users.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));
        when(invoices.findLockedById(77L)).thenReturn(Optional.of(foreignInvoice));

        assertThrows(ResourceNotFoundException.class,
                () -> service().confirmCodOrder(21L, List.of(77L), "admin@example.com"));

        foreignInvoice.setCustomerId(4L);
        foreignInvoice.setStatus(InvoiceStatus.PAID);
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service().confirmCodOrder(21L, List.of(77L), "admin@example.com"));
        assertEquals("INVOICE_ALREADY_PAID", exception.getCode());
        verify(payments, never()).save(org.mockito.ArgumentMatchers.any());
    }

    private PaymentServiceImpl service() {
        return new PaymentServiceImpl(payments, invoices, orders, customers, users, eventPublisher, "TMN", SECRET,
                "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "http://localhost:8080/ipn",
                "http://localhost:5173", false, "test");
    }

    private OutboundOrder codOrder() {
        OutboundOrder order = new OutboundOrder();
        order.setId(21L);
        order.setOrderCode("OUT-21");
        order.setCustomerId(4L);
        order.setStatus(OutboundStatus.DELIVERED);
        order.setCodAmount(new BigDecimal("500.00"));
        order.setCodStatus(CodStatus.COLLECTED);
        return order;
    }

    private Customer customerWithId(Long id, Long userId) throws Exception {
        Customer customer = new Customer();
        Field idField = Customer.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(customer, id);
        customer.setUserId(userId);
        return customer;
    }

    private Payment pendingPayment() {
        Payment payment = new Payment();
        payment.setInvoiceId(9L);
        payment.setVnpTxnRef(TXN_REF);
        payment.setAmount(new BigDecimal("125.50"));
        payment.setStatus(PaymentStatus.PENDING);
        return payment;
    }

    private Invoice unpaidInvoice() {
        Invoice invoice = new Invoice();
        invoice.setId(9L);
        invoice.setInvoiceCode("INV-9");
        invoice.setStatus(InvoiceStatus.UNPAID);
        return invoice;
    }

    private void stubPendingPayment(Payment payment, Invoice invoice) {
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(payments.findLockedByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        when(invoices.findLockedById(9L)).thenReturn(Optional.of(invoice));
    }

    private Map<String, String> signed(Map<String, String> original) throws Exception {
        Map<String, String> parameters = new TreeMap<>(original);
        parameters.put("vnp_SecureHash", hmac(encoded(parameters)));
        return parameters;
    }

    private String encoded(Map<String, String> parameters) {
        return new TreeMap<>(parameters).entrySet().stream()
                .map(e -> URLEncoder.encode(e.getKey(), StandardCharsets.UTF_8) + "="
                        + URLEncoder.encode(e.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    private String hmac(String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA512");
        mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA512"));
        return java.util.HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }
}
