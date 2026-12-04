package com.warehouse.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.invoice.model.Invoice;
import com.warehouse.invoice.repository.InvoiceRepository;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class InvoiceOverdueSchedulerTest {
    @Mock private InvoiceRepository invoices;
    @InjectMocks private InvoiceOverdueScheduler scheduler;

    @Test
    void marksOnlyRepositorySelectedUnpaidOverdueInvoices() {
        Invoice overdue = new Invoice();
        overdue.setStatus(InvoiceStatus.UNPAID);
        when(invoices.findLockedByStatusAndDueDateBefore(InvoiceStatus.UNPAID.name(),
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))).thenReturn(List.of(overdue));

        scheduler.markOverdueInvoices();

        assertEquals(InvoiceStatus.OVERDUE, overdue.getStatus());
        verify(invoices).findLockedByStatusAndDueDateBefore(InvoiceStatus.UNPAID.name(),
                LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")));
    }
}
