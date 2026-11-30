package com.warehouse.invoice.dto;

import java.math.BigDecimal;

public record InvoiceItemResponse(Long id, String description, BigDecimal quantity,
        String unit, BigDecimal unitPrice, BigDecimal lineAmount, Long tariffId,
        String tariffCode, String tariffName) {
    public InvoiceItemResponse(Long id, String description, BigDecimal quantity, String unit,
            BigDecimal unitPrice, BigDecimal lineAmount) {
        this(id, description, quantity, unit, unitPrice, lineAmount, null, null, null);
    }
}
