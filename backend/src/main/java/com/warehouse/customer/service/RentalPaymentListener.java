package com.warehouse.customer.service;

import com.warehouse.payment.service.InvoicePaidEvent;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class RentalPaymentListener {
    private final RentalBillingService rentals;
    private final EntityManager entities;
    public RentalPaymentListener(RentalBillingService rentals, EntityManager entities) { this.rentals=rentals; this.entities=entities; }
    @TransactionalEventListener(phase=TransactionPhase.BEFORE_COMMIT)
    public void paid(InvoicePaidEvent event) {
        entities.flush();
        rentals.paid(event.invoiceId());
    }
}
