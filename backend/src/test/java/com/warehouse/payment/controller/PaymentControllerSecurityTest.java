package com.warehouse.payment.controller;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.Carrier;
import com.warehouse.common.enums.CodStatus;
import com.warehouse.common.enums.OutboundStatus;
import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.enums.PaymentStatus;
import com.warehouse.common.response.PageResponse;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.outbound.dto.ConfirmCodRequest;
import com.warehouse.outbound.dto.UpdateCodStatusRequest;
import com.warehouse.payment.dto.CodConfirmationResponse;
import com.warehouse.payment.dto.CodOrderResponse;
import com.warehouse.payment.dto.CodSummaryResponse;
import com.warehouse.payment.dto.PaymentResponse;
import com.warehouse.payment.dto.VnpayIpnResponse;
import com.warehouse.payment.service.PaymentService;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.data.domain.Pageable;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-that-is-long-enough-for-hs256",
        "app.google.oauth-enabled=false"
})
@AutoConfigureMockMvc
class PaymentControllerSecurityTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private PaymentService paymentService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private CustomerRepository customerRepository;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", PaymentControllerSecurityTest::testDatabaseUrl);
        registry.add("spring.datasource.username", () -> System.getProperty("mysql.integration.username", "root"));
        registry.add("spring.datasource.password", () -> System.getProperty("mysql.integration.password", ""));
    }

    private static String testDatabaseUrl() {
        String url = System.getProperty("mysql.integration.url");
        if (url == null || !url.contains("warehouse_db_test")) {
            throw new IllegalStateException("BE2 controller tests must use warehouse_db_test");
        }
        return url;
    }

    @Test
    void onlyAdministratorCanUseCodReconciliationEndpoints() throws Exception {
        mvc.perform(get("/api/v1/cod/orders").with(authenticatedAs(UserRole.WAREHOUSE_STAFF)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mvc.perform(post("/api/v1/outbound-orders/21/cod/confirm")
                        .with(authenticatedAs(UserRole.WAREHOUSE_STAFF)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void warehouseStaffCannotListAllPayments() throws Exception {
        mvc.perform(get("/api/v1/payments").with(authenticatedAs(UserRole.WAREHOUSE_STAFF)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void mockVnpayIpnIsAdminOnly() throws Exception {
        when(paymentService.processMockIpn("WH-TEST-1", "00", new java.math.BigDecimal("125.50")))
                .thenReturn(new VnpayIpnResponse("00", "Confirm Success"));

        mvc.perform(post("/api/v1/payments/vnpay/ipn/mock")
                        .with(authenticatedAs(UserRole.WAREHOUSE_STAFF))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"txnRef\":\"WH-TEST-1\",\"responseCode\":\"00\",\"amount\":125.50}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));

        mvc.perform(post("/api/v1/payments/vnpay/ipn/mock")
                        .with(authenticatedAs(UserRole.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"txnRef\":\"WH-TEST-1\",\"responseCode\":\"00\",\"amount\":125.50}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("00"));
    }

    @Test
    void publicVnpayIpnReturnsGatewayProtocolResponse() throws Exception {
        when(paymentService.processVnpayIpn(anyMap()))
                .thenReturn(new VnpayIpnResponse("97", "Invalid signature"));

        mvc.perform(get("/api/v1/payments/vnpay/ipn")
                        .param("vnp_TxnRef", "WH-TEST-1")
                        .param("vnp_SecureHash", "bad"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.RspCode").value("97"))
                .andExpect(jsonPath("$.Message").value("Invalid signature"));
    }

    @Test
    void administratorPaymentSearchAndCustomerPaymentDetailReturnApiEnvelope() throws Exception {
        stubCustomerProfile();
        when(paymentService.getPayments(isNull(), isNull(), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(paymentResponse()), 0, 10, 1, 1));
        when(paymentService.getPayment(15L, "customer@example.com", false)).thenReturn(paymentResponse());

        mvc.perform(get("/api/v1/payments")
                        .with(principal(UserRole.ADMIN, "admin@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].invoiceCode").value("INV-7"))
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get("/api/v1/payments/15")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("SUCCESS"));

        verify(paymentService).getPayment(15L, "customer@example.com", false);
    }

    @Test
    void vnpayBrowserReturnRedirectsToServiceLocation() throws Exception {
        when(paymentService.getVnpayReturnResult(anyMap())).thenReturn("https://frontend.example/payment-result?status=success");

        mvc.perform(get("/api/v1/payments/vnpay/return")
                        .param("vnp_TxnRef", "WH-TEST-1")
                        .param("vnp_ResponseCode", "00"))
                .andExpect(status().isFound())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .header().string("Location", "https://frontend.example/payment-result?status=success"));
    }

    @Test
    void adminCanReadCodOrdersSummaryAndApplyCodStatus() throws Exception {
        when(paymentService.getCodOrders(eq("COLLECTED"), eq(Carrier.GHN), eq(7L), eq("OUT"), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(codOrder()), 0, 10, 1, 1));
        when(paymentService.getCodSummary()).thenReturn(new CodSummaryResponse(2, new BigDecimal("200.00"),
                new BigDecimal("100.00"), BigDecimal.ZERO, BigDecimal.ZERO));
        when(paymentService.updateCodStatus(21L, CodStatus.COLLECTED)).thenReturn(codOrder());

        mvc.perform(get("/api/v1/cod/orders")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .param("codStatus", "COLLECTED")
                        .param("carrier", "GHN")
                        .param("customerId", "7")
                        .param("keyword", "OUT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].orderCode").value("OUT-21"));
        mvc.perform(get("/api/v1/cod/orders/summary")
                        .with(principal(UserRole.ADMIN, "admin@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pendingCount").value(2));
        mvc.perform(patch("/api/v1/outbound-orders/21/cod/status")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"codStatus\":\"COLLECTED\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.codStatus").value("COLLECTED"));
    }

    @Test
    void customerCanListOwnCodOrdersAndAdminCanConfirmReconciliation() throws Exception {
        stubCustomerProfile();
        when(paymentService.getMyCodOrders(eq("customer@example.com"), eq("PENDING_RECONCILE"), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(codOrder()), 0, 10, 1, 1));
        when(paymentService.confirmCodOrder(21L, List.of(7L), "admin@example.com"))
                .thenReturn(new CodConfirmationResponse(21L, new BigDecimal("500.00"), new BigDecimal("100.00"),
                        new BigDecimal("400.00"), CodStatus.CONFIRMED, List.of()));

        mvc.perform(get("/api/v1/cod/me")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .param("codStatus", "PENDING_RECONCILE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].orderId").value(21));
        mvc.perform(post("/api/v1/outbound-orders/21/cod/confirm")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"offsetInvoiceIds\":[7]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.codStatus").value("CONFIRMED"))
                .andExpect(jsonPath("$.data.remainingAmount").value(400.0));
    }

    @Test
    void invalidMockIpnBodyReturnsValidationEnvelope() throws Exception {
        mvc.perform(post("/api/v1/payments/vnpay/ipn/mock")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"txnRef\":\"\",\"responseCode\":\"00\",\"amount\":0}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    private PaymentResponse paymentResponse() {
        return new PaymentResponse(15L, 7L, "INV-7", PaymentMethod.VNPAY, new BigDecimal("100.00"),
                PaymentStatus.SUCCESS, null, "WH-TEST-1", "987654", "NCB", "00", LocalDateTime.now());
    }

    private CodOrderResponse codOrder() {
        return new CodOrderResponse(21L, "OUT-21", "TRACK-21", Carrier.GHN, "Acme", "Receiver", "Address",
                OutboundStatus.DELIVERED, new BigDecimal("500.00"), CodStatus.COLLECTED,
                new BigDecimal("100.00"), new BigDecimal("400.00"));
    }

    private void stubCustomerProfile() {
        User user = new User();
        user.setId(7L);
        when(userRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.existsByUserId(7L)).thenReturn(true);
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor principal(UserRole role, String email) {
        return authentication(UsernamePasswordAuthenticationToken.authenticated(
                new SessionPrincipal(email, role), "test",
                List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedAs(UserRole role) {
        return user("be2-test-user").roles(role.name());
    }
}
