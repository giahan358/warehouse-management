package com.warehouse.email.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

import com.warehouse.common.enums.EmailNotificationStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.exception.ResourceNotFoundException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.email.model.EmailNotification;
import com.warehouse.email.repository.EmailNotificationRepository;
import com.warehouse.invoice.model.Invoice;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.outbound.model.OutboundOrder;
import com.warehouse.outbound.repository.OutboundOrderRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.lang.reflect.Field;
import java.util.Optional;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {
    @Mock private JavaMailSender mailSender;
    @Mock private EmailNotificationRepository notifications;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;
    @Mock private OutboundOrderRepository orders;
    @Mock private InvoiceRepository invoices;

    @Test
    void invoiceEmailFallsBackToAccountAddressAndRecordsSentStatus() throws Exception {
        Customer customer = new Customer();
        setId(customer, 4L);
        customer.setUserId(8L);
        customer.setBusinessName("Acme");
        customer.setBillingEmail(" ");
        User account = new User();
        account.setEmail("billing@example.com");
        Invoice invoice = new Invoice();
        invoice.setId(12L);
        invoice.setCustomerId(4L);
        invoice.setInvoiceCode("INV-12");
        invoice.setStatus(com.warehouse.common.enums.InvoiceStatus.UNPAID);
        invoice.setTotalAmount(new BigDecimal("55.00"));
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(users.findById(8L)).thenReturn(Optional.of(account));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EmailService service = new EmailService(mailSender, notifications, customers, users,
                orders, invoices, "sender@example.com");

        var result = service.sendInvoiceEmail(12L, null);

        assertEquals(EmailNotificationStatus.SENT, result.status());
        assertEquals("billing@example.com", result.recipientEmail());
        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        assertEquals("billing@example.com", messageCaptor.getValue().getTo()[0]);
        org.junit.jupiter.api.Assertions.assertTrue(messageCaptor.getValue().getText().contains("Trạng thái: Chưa thanh toán"));
        org.junit.jupiter.api.Assertions.assertFalse(messageCaptor.getValue().getText().contains("UNPAID"));
        verify(notifications, org.mockito.Mockito.times(2)).save(any(EmailNotification.class));
    }

    @Test
    void invoiceEmailPrefersCustomersBillingAddressOverAccountAddress() throws Exception {
        Customer customer = new Customer();
        setId(customer, 4L);
        customer.setUserId(8L);
        customer.setBusinessName("Acme");
        customer.setBillingEmail("ap@acme.example");
        Invoice invoice = new Invoice();
        invoice.setId(12L);
        invoice.setCustomerId(4L);
        invoice.setInvoiceCode("INV-12");
        invoice.setTotalAmount(new BigDecimal("55.00"));
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EmailService service = new EmailService(mailSender, notifications, customers, users,
                orders, invoices, "sender@example.com");

        var result = service.sendInvoiceEmail(12L, null);

        assertEquals("ap@acme.example", result.recipientEmail());
        verify(users, org.mockito.Mockito.never()).findById(8L);
        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        assertEquals("ap@acme.example", messageCaptor.getValue().getTo()[0]);
    }

    @Test
    void smtpFailureIsRecordedAsFailedNotification() throws Exception {
        Customer customer = new Customer();
        setId(customer, 4L);
        customer.setUserId(8L);
        customer.setBillingEmail("billing@example.com");
        Invoice invoice = new Invoice();
        invoice.setId(12L);
        invoice.setCustomerId(4L);
        invoice.setInvoiceCode("INV-12");
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new MailSendException("SMTP unavailable")).when(mailSender).send(any(SimpleMailMessage.class));
        EmailService service = new EmailService(mailSender, notifications, customers, users,
                orders, invoices, "sender@example.com");

        var result = service.sendInvoiceEmail(12L, null);

        assertEquals(EmailNotificationStatus.FAILED, result.status());
        assertEquals("billing@example.com", result.recipientEmail());
        org.junit.jupiter.api.Assertions.assertTrue(result.errorMessage().contains("SMTP unavailable"));
    }

    @Test
    void customerEmailHistoryIgnoresRequestedCustomerIdAndUsesOwnProfile() throws Exception {
        User account = new User();
        account.setId(5L);
        Customer customer = new Customer();
        setId(customer, 8L);
        customer.setUserId(5L);
        var pageable = PageRequest.of(0, 10);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(notifications.search(8L, null, null, null, pageable))
                .thenReturn(new PageImpl<>(java.util.List.of(), pageable, 0));
        EmailService service = new EmailService(mailSender, notifications, customers, users,
                orders, invoices, "sender@example.com");

        var result = service.getHistory("owner@example.com", "CUSTOMER", null, 999L, null, pageable);

        assertEquals(0, result.totalElements());
        verify(notifications).search(8L, null, null, null, pageable);
    }

    @Test
    void customerCannotReadAnotherCustomersNotification() throws Exception {
        EmailNotification notification = new EmailNotification();
        notification.setId(15L);
        notification.setCustomerId(9L);
        User account = new User();
        account.setId(5L);
        Customer ownCustomer = new Customer();
        setId(ownCustomer, 8L);
        ownCustomer.setUserId(5L);
        when(notifications.findById(15L)).thenReturn(Optional.of(notification));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(ownCustomer));
        EmailService service = new EmailService(mailSender, notifications, customers, users,
                orders, invoices, "sender@example.com");

        org.junit.jupiter.api.Assertions.assertThrows(ResourceNotFoundException.class,
                () -> service.getById(15L, "owner@example.com", "CUSTOMER"));
    }

    @Test
    void manuallySentOutboundEmailUsesOrderDetailsAndRecordsStaffActor() throws Exception {
        Customer customer = customer(4L, 8L, "ap@acme.example");
        OutboundOrder order = new OutboundOrder();
        order.setId(21L);
        order.setCustomerId(4L);
        order.setOrderCode("OUT-21");
        order.setRecipientName("Receiver");
        order.setCarrier(null);
        order.setTrackingCode(null);
        User staff = new User();
        staff.setId(9L);
        when(orders.findById(21L)).thenReturn(Optional.of(order));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(users.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(staff));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        EmailService service = service("sender@example.com");

        var result = service.sendOutboundOrderManually(21L, "staff@example.com");

        assertEquals(EmailNotificationStatus.SENT, result.status());
        assertEquals(21L, result.outboundOrderId().longValue());
        assertEquals(9L, result.sentBy().longValue());
        assertEquals("ap@acme.example", result.recipientEmail());
        org.junit.jupiter.api.Assertions.assertTrue(result.content().contains("Receiver"));
        org.junit.jupiter.api.Assertions.assertTrue(result.content().contains("OUT-21"));
        verify(mailSender).send(any(SimpleMailMessage.class));
    }

    @Test
    void automaticOutboundEmailReportsMissingOrderOrCustomer() {
        EmailService service = service("sender@example.com");
        when(orders.findById(99L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service.sendOutboundOrderNotification(99L, null));

        OutboundOrder order = new OutboundOrder();
        order.setId(22L);
        order.setCustomerId(404L);
        when(orders.findById(22L)).thenReturn(Optional.of(order));
        when(customers.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> service.sendOutboundOrderNotification(22L, null));
        verifyNoInteractions(mailSender, notifications);
    }

    @Test
    void notificationFailsWithoutRecipientAndDoesNotCallMailServer() throws Exception {
        Customer customer = customer(4L, 8L, null);
        Invoice invoice = invoice(12L, 4L);
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(users.findById(8L)).thenReturn(Optional.empty());
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service("sender@example.com").sendInvoiceEmail(12L, null);

        assertEquals(EmailNotificationStatus.FAILED, result.status());
        assertEquals("", result.recipientEmail());
        org.junit.jupiter.api.Assertions.assertTrue(result.errorMessage() != null && !result.errorMessage().isBlank());
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
        verify(notifications, org.mockito.Mockito.times(2)).save(any(EmailNotification.class));
    }

    @Test
    void notificationFailsWithoutConfiguredSender() throws Exception {
        Customer customer = customer(4L, 8L, "ap@acme.example");
        Invoice invoice = invoice(12L, 4L);
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var result = service("").sendInvoiceEmail(12L, null);

        assertEquals(EmailNotificationStatus.FAILED, result.status());
        org.junit.jupiter.api.Assertions.assertTrue(result.errorMessage() != null && !result.errorMessage().isBlank());
        verify(mailSender, never()).send(any(SimpleMailMessage.class));
    }


    @Test
    void historyRejectsUnknownRoleInvalidStatusAndInvalidPageSize() {
        EmailService service = service("sender@example.com");
        var pageable = PageRequest.of(0, 10);

        BusinessException roleError = assertThrows(BusinessException.class,
                () -> service.getHistory("x@example.com", "UNKNOWN", null, null, null, pageable));
        BusinessException statusError = assertThrows(BusinessException.class,
                () -> service.getHistory("admin@example.com", "ADMIN", "UNKNOWN", null, null, pageable));
        BusinessException pageError = assertThrows(BusinessException.class,
                () -> service.getHistory("admin@example.com", "ADMIN", null, null, null, PageRequest.of(0, 101)));

        assertEquals("FORBIDDEN", roleError.getCode());
        assertEquals("INVALID_REQUEST", statusError.getCode());
        assertEquals("INVALID_REQUEST", pageError.getCode());
        verifyNoInteractions(notifications);
    }

    @Test
    void staffHistoryRequiresAnExistingStaffAccount() {
        when(users.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service("sender@example.com").getHistory("missing@example.com", "WAREHOUSE_STAFF",
                        null, null, null, PageRequest.of(0, 10)));

        assertEquals("FORBIDDEN", exception.getCode());
        verifyNoInteractions(notifications);
    }

    @Test
    void customerHistoryRejectsMissingAccountAndMissingProfile() {
        User account = new User();
        account.setId(5L);
        when(users.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());
        when(users.findByEmailIgnoreCase("profile-missing@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.empty());

        BusinessException accountError = assertThrows(BusinessException.class,
                () -> service("sender@example.com").getHistory("missing@example.com", "CUSTOMER",
                        null, null, null, PageRequest.of(0, 10)));
        assertEquals("UNAUTHENTICATED", accountError.getCode());
        assertThrows(ResourceNotFoundException.class,
                () -> service("sender@example.com").getHistory("profile-missing@example.com", "CUSTOMER",
                        null, null, null, PageRequest.of(0, 10)));
        verifyNoInteractions(notifications);
    }

    @Test
    void administratorAndOwningStaffCanReadNotificationById() {
        EmailNotification notification = notification(15L, 4L, 9L, EmailNotificationStatus.SENT);
        User staff = new User();
        staff.setId(9L);
        when(notifications.findById(15L)).thenReturn(Optional.of(notification));
        when(users.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(staff));

        var adminResult = service("sender@example.com").getById(15L, "admin@example.com", "ADMIN");
        var staffResult = service("sender@example.com").getById(15L, "staff@example.com", "WAREHOUSE_STAFF");

        assertEquals(EmailNotificationStatus.SENT, adminResult.status());
        assertEquals(15L, staffResult.id().longValue());
    }

    @Test
    void customerCanReadTheirOwnNotification() throws Exception {
        EmailNotification notification = notification(15L, 8L, 9L, EmailNotificationStatus.SENT);
        User account = new User();
        account.setId(5L);
        Customer customer = customer(8L, 5L, null);
        when(notifications.findById(15L)).thenReturn(Optional.of(notification));
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));

        var result = service("sender@example.com").getById(15L, "owner@example.com", "CUSTOMER");

        assertEquals(15L, result.id().longValue());
        assertEquals(8L, result.customerId().longValue());
    }

    @Test
    void staffCannotReadNotificationSentByAnotherAccount() {
        EmailNotification notification = notification(15L, 4L, 8L, EmailNotificationStatus.SENT);
        User staff = new User();
        staff.setId(9L);
        when(notifications.findById(15L)).thenReturn(Optional.of(notification));
        when(users.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(staff));

        assertThrows(ResourceNotFoundException.class,
                () -> service("sender@example.com").getById(15L, "staff@example.com", "WAREHOUSE_STAFF"));
    }

    @Test
    void staffCannotReadNotificationWhenTheirAccountIsMissing() {
        EmailNotification notification = notification(15L, 4L, 9L, EmailNotificationStatus.SENT);
        when(notifications.findById(15L)).thenReturn(Optional.of(notification));
        when(users.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service("sender@example.com").getById(15L, "missing@example.com", "WAREHOUSE_STAFF"));

        assertEquals("FORBIDDEN", exception.getCode());
    }

    @Test
    void testEmailValidatesRecipientConfigurationAndSmtpFailure() {
        EmailService service = service("sender@example.com");
        BusinessException nullRecipient = assertThrows(BusinessException.class,
                () -> service.sendTestEmail(null));
        assertEquals("INVALID_REQUEST", nullRecipient.getCode());
        BusinessException missingRecipient = assertThrows(BusinessException.class,
                () -> service.sendTestEmail("  "));
        assertEquals("INVALID_REQUEST", missingRecipient.getCode());

        BusinessException missingSender = assertThrows(BusinessException.class,
                () -> service("").sendTestEmail("to@example.com"));
        assertEquals("EMAIL_NOT_CONFIGURED", missingSender.getCode());

        doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender).send(any(SimpleMailMessage.class));
        BusinessException sendFailure = assertThrows(BusinessException.class,
                () -> service.sendTestEmail(" to@example.com "));
        assertEquals("EMAIL_SEND_FAILED", sendFailure.getCode());
    }

    @Test
    void testEmailSendsToTrimmedAddress() {
        service("sender@example.com").sendTestEmail(" to@example.com ");

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        assertEquals("to@example.com", messageCaptor.getValue().getTo()[0]);
        assertEquals("sender@example.com", messageCaptor.getValue().getFrom());
    }

    @Test
    void failedNotificationErrorMessageIsLimitedToTwoThousandCharacters() throws Exception {
        Customer customer = customer(4L, 8L, "ap@acme.example");
        Invoice invoice = invoice(12L, 4L);
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new MailSendException("x".repeat(2100))).when(mailSender).send(any(SimpleMailMessage.class));

        var result = service("sender@example.com").sendInvoiceEmail(12L, null);

        assertEquals(2000, result.errorMessage().length());
    }

    @Test
    void failedNotificationUsesExceptionTypeWhenSmtpMessageIsNull() throws Exception {
        Customer customer = customer(4L, 8L, "ap@acme.example");
        Invoice invoice = invoice(12L, 4L);
        when(invoices.findById(12L)).thenReturn(Optional.of(invoice));
        when(customers.findById(4L)).thenReturn(Optional.of(customer));
        when(notifications.save(any(EmailNotification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        doThrow(new MailSendException((String) null)).when(mailSender).send(any(SimpleMailMessage.class));

        var result = service("sender@example.com").sendInvoiceEmail(12L, null);

        assertEquals("MailSendException", result.errorMessage());
    }

    @Test
    void missingInvoiceAndUnsupportedNotificationRoleAreRejected() {
        when(invoices.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> service("sender@example.com").sendInvoiceEmail(404L, null));

        EmailNotification notification = notification(15L, 4L, 9L, EmailNotificationStatus.SENT);
        when(notifications.findById(15L)).thenReturn(Optional.of(notification));
        BusinessException exception = assertThrows(BusinessException.class,
                () -> service("sender@example.com").getById(15L, "x@example.com", "UNKNOWN"));
        assertEquals("FORBIDDEN", exception.getCode());

        when(notifications.findById(404L)).thenReturn(Optional.empty());
        assertThrows(ResourceNotFoundException.class,
                () -> service("sender@example.com").getById(404L, "admin@example.com", "ADMIN"));
    }

    private EmailService service(String sender) {
        return new EmailService(mailSender, notifications, customers, users, orders, invoices, sender);
    }

    private Customer customer(Long id, Long userId, String billingEmail) throws Exception {
        Customer customer = new Customer();
        setId(customer, id);
        customer.setUserId(userId);
        customer.setBusinessName("Acme");
        customer.setBillingEmail(billingEmail);
        return customer;
    }

    private Invoice invoice(Long id, Long customerId) {
        Invoice invoice = new Invoice();
        invoice.setId(id);
        invoice.setCustomerId(customerId);
        invoice.setInvoiceCode("INV-" + id);
        invoice.setDescription("Storage service");
        invoice.setTotalAmount(new BigDecimal("55.00"));
        return invoice;
    }

    private EmailNotification notification(Long id, Long customerId, Long sentBy,
            EmailNotificationStatus status) {
        EmailNotification notification = new EmailNotification();
        notification.setId(id);
        notification.setCustomerId(customerId);
        notification.setSentBy(sentBy);
        notification.setRecipientEmail("to@example.com");
        notification.setSubject("Subject");
        notification.setContent("Body");
        notification.setStatus(status);
        return notification;
    }

    private void setId(Customer customer, Long id) throws Exception {
        Field idField = Customer.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(customer, id);
    }
}
