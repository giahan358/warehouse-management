package com.warehouse.inventory.dto;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CountInventoryAuditItemRequest(
        @NotNull @PositiveOrZero @Digits(integer=9,fraction=3) BigDecimal countedQuantity,
        @Size(max=1000) String note) {}
