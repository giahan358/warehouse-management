package com.warehouse.email.service;

import com.warehouse.payment.service.InvoicePaidEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
@Slf4j
public class InvoicePaymentEmailListener {
    private final EmailService emailService;

    public InvoicePaymentEmailListener(EmailService emailService) {
        this.emailService = emailService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onInvoicePaid(InvoicePaidEvent event) {
        try {
            emailService.sendPaidInvoiceEmail(event.invoiceId());
        } catch (RuntimeException exception) {
            log.error("Unable to send payment confirmation for invoice {}", event.invoiceId(), exception);
        }
    }
}
