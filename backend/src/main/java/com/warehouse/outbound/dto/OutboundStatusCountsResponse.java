package com.warehouse.outbound.dto;

public record OutboundStatusCountsResponse(
        long pending,
        long preparing,
        long packed,
        long inDelivery,
        long delivered,
        long returned,
        long cancelled,
        long pickedUp,
        long deliveredToRecipient) {
    public OutboundStatusCountsResponse(long pending, long preparing, long packed, long inDelivery,
            long delivered, long returned, long cancelled) {
        this(pending,preparing,packed,inDelivery,delivered,returned,cancelled,0,delivered);
    }
}
