package com.warehouse.email.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.warehouse.outbound.service.OutboundInDeliveryEvent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@ExtendWith(MockitoExtension.class)
class OutboundEmailListenerTest {
    @Mock private EmailService emailService;

    @Test
    void deliveryEmailFailureDoesNotUndoTheDeliveredOrder() {
        var listener = new OutboundEmailListener(emailService);
        doThrow(new IllegalStateException("mail unavailable")).when(emailService).sendOutboundDeliveredNotification(21L);
        assertDoesNotThrow(() -> listener.onOrderDelivered(new com.warehouse.outbound.service.OutboundDeliveredEvent(21L)));
        verify(emailService).sendOutboundDeliveredNotification(21L);
    }

    @Test
    void notificationRunsAfterCommitAndMailFailureDoesNotThrowBackToCaller() {
        OutboundEmailListener listener = new OutboundEmailListener(emailService);
        doThrow(new IllegalStateException("mail failure"))
                .when(emailService).sendOutboundOrderNotification(21L, "staff@example.com");

        TransactionalEventListener annotation = getListenerAnnotation();
        assertEquals(TransactionPhase.AFTER_COMMIT, annotation.phase());
        assertDoesNotThrow(() -> listener.onOrderInDelivery(new OutboundInDeliveryEvent(21L, "staff@example.com")));
        verify(emailService).sendOutboundOrderNotification(21L, "staff@example.com");
    }

    private TransactionalEventListener getListenerAnnotation() {
        try {
            return OutboundEmailListener.class.getMethod("onOrderInDelivery", OutboundInDeliveryEvent.class)
                    .getAnnotation(TransactionalEventListener.class);
        } catch (NoSuchMethodException exception) {
            throw new AssertionError(exception);
        }
    }
}
