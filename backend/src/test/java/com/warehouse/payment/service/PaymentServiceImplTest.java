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
import java.util.TreeMap;
import java.util.stream.Collectors;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentServiceImplTest {
    private static final String SECRET = "test-hash-secret";
    private static final String TXN_REF = "WH-TEST-1";

    @Mock private PaymentRepository payments;
    @Mock private InvoiceRepository invoices;
    @Mock private OutboundOrderRepository orders;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;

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
        PaymentServiceImpl unconfigured = new PaymentServiceImpl(payments, invoices, orders, customers, users,
                "", "", "https://sandbox.vnpayment.vn/paymentv2/vpcpay.html", "",
                "http://localhost:5173", false, "test");

        BusinessException exception = org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> unconfigured.createVnpayPayment(9L, "owner@example.com"));

        assertEquals("VNPAY_NOT_CONFIGURED", exception.getCode());
        verify(invoices, never()).findLockedById(9L);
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
        payment.setStatus(PaymentStatus.PENDING);
        when(payments.findByVnpTxnRef(TXN_REF)).thenReturn(Optional.of(payment));
        PaymentServiceImpl service = service();

        String redirect = service.getVnpayReturnResult(signed(Map.of("vnp_TxnRef", TXN_REF)));

        assertEquals("http://localhost:5173/customer/invoices?paymentResult=pending", redirect);
        assertEquals(PaymentStatus.PENDING, payment.getStatus());
        verify(payments, never()).save(payment);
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
        PaymentServiceImpl developmentService = new PaymentServiceImpl(payments, invoices, orders, customers, users,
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

    private PaymentServiceImpl service() {
        return new PaymentServiceImpl(payments, invoices, orders, customers, users, "TMN", SECRET,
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
