package com.warehouse.email.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;

import com.warehouse.common.enums.EmailNotificationStatus;
import com.warehouse.common.exception.ResourceNotFoundException;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.email.model.EmailNotification;
import com.warehouse.email.repository.EmailNotificationRepository;
import com.warehouse.invoice.model.Invoice;
import com.warehouse.invoice.repository.InvoiceRepository;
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

    private void setId(Customer customer, Long id) throws Exception {
        Field idField = Customer.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(customer, id);
    }
}
