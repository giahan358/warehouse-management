package com.warehouse.invoice.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.common.response.PageResponse;
import com.warehouse.invoice.dto.CreateInvoiceRequest;
import com.warehouse.invoice.dto.CurrentInvoiceResponse;
import com.warehouse.invoice.dto.InvoiceDetailResponse;
import com.warehouse.invoice.dto.InvoiceLineRequest;
import com.warehouse.invoice.dto.InvoiceListResponse;
import com.warehouse.invoice.dto.InvoiceSummaryResponse;
import com.warehouse.invoice.dto.PaymentUrlResponse;
import com.warehouse.invoice.service.InvoiceService;
import com.warehouse.notification.service.NotificationService;
import com.warehouse.payment.service.PaymentService;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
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
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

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
    @MockitoBean private NotificationService notificationService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private CustomerRepository customerRepository;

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

    @Test
    void administratorCanReadSummaryAndCreateInvoice() throws Exception {
        when(invoiceService.getSummary("2026-03"))
                .thenReturn(new InvoiceSummaryResponse(8, 2, 1, new BigDecimal("100.00"), new BigDecimal("50.00")));
        when(invoiceService.create(any(CreateInvoiceRequest.class), eq("admin@example.com")))
                .thenReturn(invoiceDetail());

        mvc.perform(get("/api/v1/invoices/summary")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .param("month", "2026-03"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalInvoices").value(8))
                .andExpect(jsonPath("$.data.totalOverdue").value(1));
        mvc.perform(post("/api/v1/invoices")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":7,"description":"Storage fee","dueDate":"2026-04-01",
                                 "vatRate":10,"items":[{"description":"Storage","quantity":1,"unit":"month","unitPrice":100}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.invoiceCode").value("INV-7"));

        verify(invoiceService).create(any(CreateInvoiceRequest.class), eq("admin@example.com"));
        verify(notificationService).createForCustomer(eq(7L), eq("INVOICE_CREATED"), any(), any(), eq("INVOICE"), eq(7L));
    }

    @Test
    void customerCanListInvoicesAndReadCurrentInvoice() throws Exception {
        stubCustomerProfile();
        InvoiceListResponse invoice = invoiceList();
        when(invoiceService.getMyInvoices(eq("customer@example.com"), eq("UNPAID"), eq("INV"), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(invoice), 0, 10, 1, 1));
        when(invoiceService.getCurrentInvoice("customer@example.com"))
                .thenReturn(new CurrentInvoiceResponse(invoice, 5L, new BigDecimal("110.00")));

        mvc.perform(get("/api/v1/invoices/me")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .param("status", "UNPAID")
                        .param("keyword", "INV"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].invoiceCode").value("INV-7"));
        mvc.perform(get("/api/v1/invoices/me/current")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.invoice.invoiceCode").value("INV-7"))
                .andExpect(jsonPath("$.data.amountDue").value(110.0));
    }

    @Test
    void invoiceDetailCancelEmailAndVnpayRoutesDelegateToServices() throws Exception {
        stubCustomerProfile();
        when(invoiceService.getById(7L, "customer@example.com", false)).thenReturn(invoiceDetail());
        when(invoiceService.cancel(7L, "duplicate")).thenReturn(invoiceDetail());
        when(paymentService.createVnpayPayment(7L, "customer@example.com"))
                .thenReturn(new PaymentUrlResponse("https://sandbox.example/pay", 15L));

        mvc.perform(get("/api/v1/invoices/7")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(7));
        mvc.perform(patch("/api/v1/invoices/7/cancel")
                        .with(principal(UserRole.ADMIN, "admin@example.com"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"duplicate\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true));
        mvc.perform(post("/api/v1/invoices/7/send-email")
                        .with(principal(UserRole.ADMIN, "admin@example.com")))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/invoices/7/payments/vnpay")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.paymentUrl").value("https://sandbox.example/pay"));

        verify(invoiceService).sendEmail(7L, "admin@example.com");
        verify(paymentService).createVnpayPayment(7L, "customer@example.com");
    }

    private InvoiceDetailResponse invoiceDetail() {
        return new InvoiceDetailResponse(7L, "INV-7", 7L, "Acme", "TAX-7", null, "Storage fee",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 1),
                new BigDecimal("100.00"), new BigDecimal("10.00"), new BigDecimal("10.00"),
                new BigDecimal("110.00"), InvoiceStatus.UNPAID, null, List.of(), List.of());
    }

    private InvoiceListResponse invoiceList() {
        return new InvoiceListResponse(7L, "INV-7", "Acme", "TAX-7", "Storage fee",
                LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 31), LocalDate.of(2026, 4, 1),
                new BigDecimal("100.00"), new BigDecimal("10.00"), new BigDecimal("10.00"),
                new BigDecimal("110.00"), InvoiceStatus.UNPAID);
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
