package com.warehouse.outbound.controller;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.Carrier;
import com.warehouse.common.enums.CodStatus;
import com.warehouse.common.enums.OutboundStatus;
import com.warehouse.common.enums.PaymentMethod;
import com.warehouse.common.response.PageResponse;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.outbound.dto.OutboundOrderDetailResponse;
import com.warehouse.outbound.dto.OutboundOrderResponse;
import com.warehouse.outbound.dto.OutboundStatusCountsResponse;
import com.warehouse.outbound.service.OutboundOrderService;
import com.warehouse.notification.service.NotificationService;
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
class OutboundOrderControllerSecurityTest {
    @Autowired private MockMvc mvc;
    @MockitoBean private OutboundOrderService outboundOrderService;
    @MockitoBean private NotificationService notificationService;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private CustomerRepository customerRepository;

    @DynamicPropertySource
    static void mysqlTestDatabase(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", OutboundOrderControllerSecurityTest::testDatabaseUrl);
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
    void warehouseStaffCannotCreateCustomerOutboundOrder() throws Exception {
        mvc.perform(post("/api/v1/outbound-orders")
                        .with(authenticatedAs(UserRole.WAREHOUSE_STAFF))
                        .contentType("application/json")
                        .content("""
                                {"recipientName":"Receiver","recipientPhone":"0900000000",
                                 "deliveryAddress":"Address","paymentMethod":"VNPAY",
                                 "items":[{"productId":1,"quantityRequested":1}]}
                                """))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void customerCannotStartWarehousePreparation() throws Exception {
        mvc.perform(patch("/api/v1/outbound-orders/21/start-preparing")
                        .with(authenticatedAs(UserRole.CUSTOMER)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("FORBIDDEN"));
    }

    @Test
    void customerOrderSearchUsesPrincipalAndReturnsPagedEnvelope() throws Exception {
        stubCustomerProfile();
        when(outboundOrderService.getOrders(eq("customer@example.com"), eq("CUSTOMER"), eq("PENDING"),
                eq(null), eq(null), eq(999L), eq(Carrier.GHN), eq("OUT"), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(new OutboundOrderResponse(21L, "OUT-21", "Acme",
                        "Receiver", "0900000000", "Address", Carrier.GHN, "TRACK-21", OutboundStatus.PENDING,
                        PaymentMethod.NO_COLLECTION, BigDecimal.ZERO, CodStatus.NONE, 0, BigDecimal.ZERO,
                        LocalDateTime.now())), 0, 10, 1, 1));

        mvc.perform(get("/api/v1/outbound-orders")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .param("status", "PENDING")
                        .param("customerId", "999")
                        .param("carrier", "GHN")
                        .param("keyword", "OUT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].orderCode").value("OUT-21"))
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void customerCanReadStatusCountsAndOrderDetail() throws Exception {
        stubCustomerProfile();
        when(outboundOrderService.getStatusCounts("customer@example.com", "CUSTOMER", null, null))
                .thenReturn(new OutboundStatusCountsResponse(1, 2, 3, 4, 5, 6, 7));
        when(outboundOrderService.getById(21L, "customer@example.com", "CUSTOMER")).thenReturn(orderDetail());

        mvc.perform(get("/api/v1/outbound-orders/status-counts")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.pending").value(1))
                .andExpect(jsonPath("$.data.cancelled").value(7));
        mvc.perform(get("/api/v1/outbound-orders/21")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.customerName").value("Acme"));
    }

    @Test
    void customerCanCreateOrderAndControllerPublishesAdminNotification() throws Exception {
        stubCustomerProfile();
        when(outboundOrderService.create(eq("customer@example.com"), any())).thenReturn(orderDetail());

        mvc.perform(post("/api/v1/outbound-orders")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .contentType("application/json")
                        .content("""
                                {"recipientName":"Receiver","recipientPhone":"0900000000",
                                 "deliveryAddress":"Address","paymentMethod":"VNPAY","carrier":"GHN",
                                 "items":[{"productId":11,"quantityRequested":2}]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.orderCode").value("OUT-21"));

        verify(notificationService).createForRoles(eq(List.of("ADMIN", "WAREHOUSE_STAFF")),
                eq("OUTBOUND_CREATED"), any(), any(), eq("OUTBOUND_ORDER"), eq(21L));
    }

    @Test
    void invalidOrderBodyReturnsValidationErrorWithoutCallingService() throws Exception {
        stubCustomerProfile();
        mvc.perform(post("/api/v1/outbound-orders")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .contentType("application/json")
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
    }

    @Test
    void warehouseTransitionDelegatesAndCreatesCustomerNotification() throws Exception {
        when(outboundOrderService.markDelivered(21L)).thenReturn(orderDetail());

        mvc.perform(patch("/api/v1/outbound-orders/21/mark-delivered")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("DELIVERED"));

        verify(notificationService).createForCustomer(eq(8L), eq("OUTBOUND_DELIVERED"), any(), any(),
                eq("OUTBOUND_ORDER"), eq(21L));
    }

    @Test
    void warehousePreparationPackingAndTrackingRoutesDelegateToService() throws Exception {
        when(outboundOrderService.startPreparing(21L)).thenReturn(orderDetail(OutboundStatus.PREPARING));
        when(outboundOrderService.updateActualQuantity(eq(21L), eq(31L),
                argThat(request -> request.quantityActual().compareTo(BigDecimal.ONE) == 0
                        && "picked".equals(request.note()))))
                .thenReturn(orderDetail(OutboundStatus.PREPARING));
        when(outboundOrderService.markPacked(21L)).thenReturn(orderDetail(OutboundStatus.PACKED));
        when(outboundOrderService.updateTracking(eq(21L),
                argThat(request -> request.carrier() == Carrier.GHN && "TRACK-NEW".equals(request.trackingCode()))))
                .thenReturn(orderDetail(OutboundStatus.PACKED));

        mvc.perform(patch("/api/v1/outbound-orders/21/start-preparing")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PREPARING"));
        mvc.perform(patch("/api/v1/outbound-orders/21/items/31/actual-quantity")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com"))
                        .contentType("application/json")
                        .content("{\"quantityActual\":1,\"note\":\"picked\"}"))
                .andExpect(status().isOk());
        mvc.perform(patch("/api/v1/outbound-orders/21/mark-packed")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("PACKED"));
        mvc.perform(patch("/api/v1/outbound-orders/21/tracking")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com"))
                        .contentType("application/json")
                        .content("{\"carrier\":\"GHN\",\"trackingCode\":\"TRACK-NEW\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void inDeliveryAndReturnedRoutesNotifyCustomer() throws Exception {
        when(outboundOrderService.markInDelivery(21L, "staff@example.com"))
                .thenReturn(orderDetail(OutboundStatus.IN_DELIVERY));
        when(outboundOrderService.markReturned(21L, "damaged"))
                .thenReturn(orderDetail(OutboundStatus.RETURNED));
        when(outboundOrderService.markReturned(21L, null))
                .thenReturn(orderDetail(OutboundStatus.RETURNED));

        mvc.perform(patch("/api/v1/outbound-orders/21/mark-in-delivery")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_DELIVERY"));
        mvc.perform(patch("/api/v1/outbound-orders/21/mark-returned")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com"))
                        .contentType("application/json")
                        .content("{\"note\":\"damaged\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("RETURNED"));
        mvc.perform(patch("/api/v1/outbound-orders/21/mark-returned")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk());

        verify(notificationService).createForCustomer(eq(8L), eq("OUTBOUND_IN_DELIVERY"), any(), any(),
                eq("OUTBOUND_ORDER"), eq(21L));
        verify(notificationService, org.mockito.Mockito.times(2)).createForCustomer(eq(8L), eq("OUTBOUND_RETURNED"), any(), any(),
                eq("OUTBOUND_ORDER"), eq(21L));
    }

    @Test
    void customerCanCancelOwnOrderAndWarehouseCanGetHandoverReport() throws Exception {
        stubCustomerProfile();
        when(outboundOrderService.cancel(21L, "customer@example.com", "CUSTOMER", null))
                .thenReturn(orderDetail(OutboundStatus.CANCELLED));
        when(outboundOrderService.cancel(21L, "customer@example.com", "CUSTOMER", "customer request"))
                .thenReturn(orderDetail(OutboundStatus.CANCELLED));
        when(outboundOrderService.getHandoverReport(21L)).thenReturn(orderDetail(OutboundStatus.IN_DELIVERY));

        mvc.perform(patch("/api/v1/outbound-orders/21/cancel")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        mvc.perform(patch("/api/v1/outbound-orders/21/cancel")
                        .with(principal(UserRole.CUSTOMER, "customer@example.com"))
                        .contentType("application/json")
                        .content("{\"reason\":\"customer request\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/outbound-orders/21/handover-report")
                        .with(principal(UserRole.WAREHOUSE_STAFF, "staff@example.com")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("IN_DELIVERY"));
    }

    private OutboundOrderDetailResponse orderDetail() {
        return orderDetail(OutboundStatus.DELIVERED);
    }

    private OutboundOrderDetailResponse orderDetail(OutboundStatus status) {
        return new OutboundOrderDetailResponse(21L, "OUT-21", 8L, "Acme", "Receiver", "0900000000",
                "Address", Carrier.GHN, "TRACK-21", null, status, PaymentMethod.NO_COLLECTION,
                BigDecimal.ZERO, CodStatus.NONE, LocalDateTime.now(), List.of());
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
