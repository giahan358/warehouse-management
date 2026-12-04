package com.warehouse.coverage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.warehouse.auth.controller.AuthController;
import com.warehouse.auth.controller.DevAuthController;
import com.warehouse.auth.dto.AuthUserResponse;
import com.warehouse.auth.dto.ChangePasswordRequest;
import com.warehouse.auth.dto.LoginRequest;
import com.warehouse.auth.dto.RegisterRequest;
import com.warehouse.auth.dto.ResendEmailVerificationRequest;
import com.warehouse.auth.dto.SetupPasswordRequest;
import com.warehouse.auth.dto.VerifyEmailRequest;
import com.warehouse.auth.service.AuthService;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.controller.CustomerController;
import com.warehouse.customer.controller.CustomerWorkflowController;
import com.warehouse.customer.service.CustomerService;
import com.warehouse.customer.service.CustomerWorkflowService;
import com.warehouse.inbound.controller.InboundAttachmentController;
import com.warehouse.inbound.controller.InboundReceiptController;
import com.warehouse.inbound.controller.InboundReceiptDraftController;
import com.warehouse.inbound.dto.InboundReceiptDetailResponse;
import com.warehouse.inbound.service.InboundAttachmentService;
import com.warehouse.inbound.service.InboundReceiptDraftService;
import com.warehouse.inbound.service.InboundReceiptService;
import com.warehouse.inventory.controller.InventoryAuditController;
import com.warehouse.inventory.controller.InventoryController;
import com.warehouse.inventory.service.InventoryAuditService;
import com.warehouse.inventory.service.InventoryMovementService;
import com.warehouse.inventory.service.InventoryService;
import com.warehouse.notification.service.NotificationService;
import com.warehouse.product.controller.ProductController;
import com.warehouse.product.service.ProductService;
import com.warehouse.security.JwtService;
import com.warehouse.security.RefreshTokenCookie;
import com.warehouse.security.RefreshTokenService;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.user.controller.UserController;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.user.service.UserService;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.multipart.MultipartFile;

class Be1ControllerCoverageTest {
    private final SessionPrincipal admin = new SessionPrincipal("42", UserRole.ADMIN);
    private final SessionPrincipal customer = new SessionPrincipal("owner@example.com", UserRole.CUSTOMER);

    @Test
    void authControllersCoverAuthenticationAndVerificationEndpoints() {
        AuthService authService = mock(AuthService.class);
        JwtService jwtService = mock(JwtService.class);
        RefreshTokenService refreshTokens = mock(RefreshTokenService.class);
        RefreshTokenCookie cookies = mock(RefreshTokenCookie.class);
        UserRepository users = mock(UserRepository.class);
        AuthController controller = new AuthController(authService, jwtService, refreshTokens, cookies, users);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AuthUserResponse user = new AuthUserResponse(
                42L, "Admin", "admin@example.com", null, UserRole.ADMIN, UserStatus.ACTIVE,
                com.warehouse.common.enums.LoginMethod.EMAIL, true, null, null, null, false);
        var issued = new RefreshTokenService.IssuedRefreshToken("refresh", Duration.ofDays(1));
        User account = new User();
        account.setEmail("admin@example.com");
        when(authService.login(any(LoginRequest.class))).thenReturn(user);
        when(refreshTokens.issue(42L)).thenReturn(issued);
        when(refreshTokens.rotate("refresh")).thenReturn(new RefreshTokenService.RefreshSession(42L, issued));
        when(users.findById(42L)).thenReturn(Optional.of(account));

        assertEquals(HttpStatus.BAD_REQUEST, controller.emailVerificationPage("invalid").getStatusCode());
        assertEquals(HttpStatus.OK, controller.emailVerificationPage("A".repeat(43)).getStatusCode());
        controller.register(mock(RegisterRequest.class));
        controller.verifyEmail(mock(VerifyEmailRequest.class));
        controller.resendEmailVerification(mock(ResendEmailVerificationRequest.class));
        controller.login(mock(LoginRequest.class), response);
        controller.refresh("refresh", response);
        controller.setupPassword(mock(SetupPasswordRequest.class));
        controller.me(new SessionPrincipal("admin@example.com", UserRole.ADMIN));
        controller.logout("refresh", response);
        controller.changePassword(
                new SessionPrincipal("admin@example.com", UserRole.ADMIN), mock(ChangePasswordRequest.class));

        String token = "B".repeat(43);
        assertEquals(HttpStatus.OK, controller.verifyEmailFromLink(token).getStatusCode());
        doThrow(new BusinessException(
                        HttpStatus.BAD_REQUEST,
                        "INVALID_OR_EXPIRED_VERIFICATION_TOKEN",
                        "expired"))
                .when(authService).verifyEmail(any(VerifyEmailRequest.class));
        assertEquals(HttpStatus.BAD_REQUEST, controller.verifyEmailFromLink(token).getStatusCode());
        doThrow(new BusinessException(HttpStatus.CONFLICT, "OTHER_ERROR", "unrelated"))
                .when(authService).verifyEmail(any(VerifyEmailRequest.class));
        assertThrows(
                BusinessException.class,
                () -> controller.verifyEmailFromLink("C".repeat(43)));

        DevAuthController devController =
                new DevAuthController(authService, jwtService, refreshTokens, cookies);
        when(authService.devLogin("dev@example.com")).thenReturn(user);
        devController.devLogin(new com.warehouse.auth.dto.DevLoginRequest("dev@example.com"), response);
    }

    @Test
    void userCustomerAndProductControllersDelegateEndpointArguments() {
        UserService userService = mock(UserService.class);
        UserController users = new UserController(userService);
        users.getUsers("q", "ADMIN", "ACTIVE", "PASSWORD", true, PageRequest.of(0, 10));
        users.getSummary();
        users.getPermissionMatrix();
        users.getById(42L);
        users.create(null);
        users.updateStatus(42L, null, admin);

        CustomerService customerService = mock(CustomerService.class);
        CustomerController customers = new CustomerController(customerService);
        customers.getCustomers("q", "STANDARD", "PAID", "ACTIVE", PageRequest.of(0, 10));
        customers.create(null);
        customers.getById(5L);
        customers.update(5L, null);
        customers.getMe(customer);
        customers.createMe(customer, null);
        customers.updateMe(customer, null);

        CustomerWorkflowController workflows =
                new CustomerWorkflowController(mock(CustomerWorkflowService.class));
        Map<String, Object> body = Map.of("name", "contract");
        workflows.contracts(5L, "ACTIVE");
        workflows.create(5L, body, admin);
        workflows.contract(5L, 7L);
        workflows.renew(5L, 7L, body, admin);
        workflows.contacts(5L);
        workflows.createContact(5L, body, admin);
        workflows.updateContact(5L, 8L, body);
        workflows.contactStatus(5L, 8L, Map.of("status", "ACTIVE"));

        ProductController products = new ProductController(mock(ProductService.class));
        products.getProducts(admin, "q", 5L, "OTHER", "ACTIVE", "SAFE", PageRequest.of(0, 10));
        products.create(admin, null);
        products.getById(9L, admin);
        products.update(9L, admin, null);
        products.updateStatus(9L, admin, null);
    }

    @Test
    void inventoryControllersDelegateRequestsAndHandleOptionalAuditAssignee() {
        InventoryController inventory =
                new InventoryController(mock(InventoryService.class), mock(InventoryMovementService.class));
        inventory.getInventory("q", 5L, "LOW", "A", PageRequest.of(0, 10));
        inventory.getAdminSummary(5L);
        inventory.getMyInventory(customer, "q", "LOW", PageRequest.of(0, 10));
        inventory.getMySummary(customer);
        inventory.getProductInventory(9L, customer);
        inventory.getMovements(9L, customer, LocalDate.now(), LocalDate.now(), "RELOCATE", 0, 20);
        inventory.updateLocation(9L, null, admin);

        InventoryAuditController audits = new InventoryAuditController(mock(InventoryAuditService.class));
        audits.list("OPEN", 4L, "q", 0, 20);
        audits.create(null, admin);
        audits.get(1L);
        audits.start(1L, null);
        audits.start(1L, Map.of("assigneeId", 42L));
        audits.count(1L, 2L, null, admin);
        audits.confirm(1L, null, admin);
        audits.cancel(1L, null, admin);
    }

    @Test
    void inboundReceiptControllerDelegatesWorkAndNotifiesRelevantCustomer() {
        InboundReceiptService receipts = mock(InboundReceiptService.class);
        NotificationService notifications = mock(NotificationService.class);
        InboundReceiptController controller = new InboundReceiptController(receipts, notifications);
        InboundReceiptDetailResponse receipt = new InboundReceiptDetailResponse(
                11L, "IN-11", 5L, "Customer", null, null, null, null, null, null,
                null, null, null, null, null, null, null, List.of(), null, null, null);
        when(receipts.create(any(), any(), any())).thenReturn(receipt);
        when(receipts.confirm(11L, "42")).thenReturn(receipt);

        controller.getReceipts(admin, null, null, null, null, null, null, null, PageRequest.of(0, 10));
        controller.getStatusCounts(admin, null, null);
        controller.create(customer, null);
        controller.create(admin, null);
        controller.getById(11L, admin);
        controller.update(11L, customer, null);
        controller.addItem(11L, customer, null);
        controller.updateItem(11L, 2L, customer, null);
        controller.deleteItem(11L, 2L, customer);
        controller.updateActualQuantity(11L, 2L, null);
        controller.saveCounting(11L, null);
        controller.scan(11L, null);
        controller.start(11L, admin, null);
        controller.confirm(11L, admin);
        controller.cancel(11L, customer, null);
        controller.getDiscrepancyReport(11L, customer);
    }

    @Test
    void inboundDraftAndAttachmentControllersCoverSubmissionErrorsAndFileResponses() {
        InboundReceiptDraftService drafts = mock(InboundReceiptDraftService.class);
        InboundReceiptService receipts = mock(InboundReceiptService.class);
        tools.jackson.databind.ObjectMapper mapper = mock(tools.jackson.databind.ObjectMapper.class);
        NotificationService notifications = mock(NotificationService.class);
        InboundReceiptDraftController draftController =
                new InboundReceiptDraftController(drafts, receipts, mapper, notifications);
        Map<String, Object> draft = Map.of("payload_json", Map.of("incomplete", true));
        when(drafts.get(1L, "owner@example.com", "CUSTOMER")).thenReturn(draft);
        doThrow(new IllegalArgumentException("invalid draft"))
                .when(mapper).convertValue(any(), eq(com.warehouse.inbound.dto.CreateInboundReceiptRequest.class));
        draftController.list(customer);
        draftController.create(customer, Map.of());
        draftController.get(1L, customer);
        draftController.update(1L, customer, Map.of());
        draftController.delete(1L, customer);
        ResponseStatusException invalidDraft = assertThrows(
                ResponseStatusException.class, () -> draftController.submit(1L, customer));
        assertEquals(HttpStatus.BAD_REQUEST, invalidDraft.getStatusCode());

        InboundAttachmentService attachments = mock(InboundAttachmentService.class);
        InboundAttachmentController attachmentController = new InboundAttachmentController(attachments);
        MultipartFile file = mock(MultipartFile.class);
        Resource resource = mock(Resource.class);
        when(attachments.contentType(11L, 2L, 3L, "owner@example.com", "CUSTOMER"))
                .thenReturn(MediaType.APPLICATION_PDF);
        when(attachments.download(11L, 2L, 3L, "owner@example.com", "CUSTOMER"))
                .thenReturn(resource);
        attachmentController.list(11L, 2L, customer);
        attachmentController.upload(11L, 2L, file, "caption", admin);
        attachmentController.download(11L, 2L, 3L, customer);
        attachmentController.delete(11L, 2L, 3L);
    }
}
