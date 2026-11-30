package com.warehouse.inventory.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record InventoryMovementResponse(Long id, Long productId, String sku, String productName,
        String type, BigDecimal delta, BigDecimal before, BigDecimal after, String locationFrom,
        String locationTo, String referenceType, Long referenceId, String note, LocalDateTime time,
        String by) {}
