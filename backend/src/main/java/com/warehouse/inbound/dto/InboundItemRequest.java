package com.warehouse.inbound.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record InboundItemRequest(
        @NotNull Long productId,
        @NotNull @Positive @Digits(integer = 9, fraction = 3) BigDecimal expectedQuantity,
        @Size(max = 5000) String note) {
    public InboundItemRequest(Long productId, BigDecimal expectedQuantity) { this(productId, expectedQuantity, null); }
}
