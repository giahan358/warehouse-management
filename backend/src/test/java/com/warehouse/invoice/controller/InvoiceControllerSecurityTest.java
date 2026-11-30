package com.warehouse.invoice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.response.PageResponse;
import com.warehouse.invoice.service.InvoiceService;
import com.warehouse.payment.service.PaymentService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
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
class InvoiceControllerSecurityTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private InvoiceService invoiceService;
    @MockitoBean private PaymentService paymentService;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", InvoiceControllerSecurityTest::testDatabaseUrl);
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
    void invoiceAdminEndpointRequiresAuthentication() throws Exception {
        mvc.perform(get("/api/v1/invoices"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("UNAUTHENTICATED"));
    }

    @Test
    void warehouseStaffCannotListAllInvoices() throws Exception {
        mvc.perform(get("/api/v1/invoices").with(authenticatedAs(UserRole.WAREHOUSE_STAFF)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void administratorCanListInvoices() throws Exception {
        when(invoiceService.getInvoices(isNull(), isNull(), isNull(), isNull(), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(), 0, 10, 0, 0));

        mvc.perform(get("/api/v1/invoices")
                        .with(authenticatedAs(UserRole.ADMIN))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void invoiceSearchReturnsRequestedPageAndAppliesFilters() throws Exception {
        PageRequest requestedPage = PageRequest.of(2, 5, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(invoiceService.getInvoices(eq("OVERDUE"), eq(7L), eq("acme"), eq("2026-03"), eq(requestedPage)))
                .thenReturn(new PageResponse<>(List.of(), 2, 5, 12, 3));

        mvc.perform(get("/api/v1/invoices")
                        .with(authenticatedAs(UserRole.ADMIN))
                        .param("status", "OVERDUE")
                        .param("customerId", "7")
                        .param("keyword", "acme")
                        .param("month", "2026-03")
                        .param("page", "2")
                        .param("size", "5")
                        .param("sort", "createdAt,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.page").value(2))
                .andExpect(jsonPath("$.data.size").value(5))
                .andExpect(jsonPath("$.data.totalElements").value(12))
                .andExpect(jsonPath("$.data.totalPages").value(3));
    }

    @Test
    void invalidInvoiceBodyReturnsValidationEnvelopeWithoutSensitiveFields() throws Exception {
        mvc.perform(post("/api/v1/invoices")
                        .with(authenticatedAs(UserRole.ADMIN))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
                .andExpect(jsonPath("$.error.stackTrace").doesNotExist())
                .andExpect(jsonPath("$.error.passwordHash").doesNotExist());
        verifyNoInteractions(invoiceService);
    }

    private org.springframework.test.web.servlet.request.RequestPostProcessor authenticatedAs(UserRole role) {
        return user("be2-test-user").roles(role.name());
    }
}
