package com.warehouse.payment.controller;

import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.common.enums.UserRole;
import com.warehouse.payment.dto.VnpayIpnResponse;
import com.warehouse.payment.service.PaymentService;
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

@EnabledIfSystemProperty(named = "mysql.integration.url", matches = "jdbc:mysql:.*warehouse_db_test.*")
@SpringBootTest(properties = {
        "app.jwt.secret=test-secret-that-is-long-enough-for-hs256",
        "app.google.oauth-enabled=false"
})
@AutoConfigureMockMvc
class PaymentControllerSecurityTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private PaymentService paymentService;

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

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedAs(UserRole role) {
        return user("be2-test-user").roles(role.name());
    }
}
