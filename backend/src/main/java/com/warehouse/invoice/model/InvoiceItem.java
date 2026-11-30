package com.warehouse.invoice.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

@Entity
@Table(name = "invoice_items")
@Getter @Setter
public class InvoiceItem {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "invoice_id", nullable = false)
    private Long invoiceId;
    @Column(nullable = false, length = 255)
    private String description;
    @Column(nullable = false, precision = 15, scale = 3)
    private BigDecimal quantity;
    @Column(nullable = false, length = 30)
    private String unit;
    @Column(name = "unit_price", nullable = false, precision = 15, scale = 2)
    private BigDecimal unitPrice;
    @Column(name = "line_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal lineAmount;
    @Column(name = "tariff_id") private Long tariffId;
    @Column(name = "tariff_code_snapshot", length = 50) private String tariffCodeSnapshot;
    @Column(name = "tariff_name_snapshot", length = 150) private String tariffNameSnapshot;
    @Column(name = "price_override_reason", length = 500) private String priceOverrideReason;
    @Column(name = "price_override_by") private Long priceOverrideBy;
}
