package com.warehouse.product.dto;

import com.warehouse.common.enums.ProductCategory;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;

public record ProductRequest(
        Long customerId,
        @NotBlank @Size(max = 100) String sku,
        @Size(max = 50) String barcode,
        @NotBlank @Size(max = 200) String name,
        ProductCategory category,
        String description,
        @NotBlank @Size(max = 30) String unit,
        @NotNull @DecimalMin(value = "0.01") BigDecimal lengthCm,
        @NotNull @DecimalMin(value = "0.01") BigDecimal widthCm,
        @NotNull @DecimalMin(value = "0.01") BigDecimal heightCm,
        @DecimalMin("0.0") BigDecimal weightKg,
        @Positive Integer unitsPerPallet,
        @Positive Short palletTiers,
        @Size(max = 255) String masterCartonDescription,
        @Positive Long preferredZoneId,
        Boolean trackExpiry,
        @Positive Short expiryWarningDays,
        Boolean fragile,
        @DecimalMin("0.0") BigDecimal minStockQuantity,
        @DecimalMin("0.0") BigDecimal maxStockQuantity) {

    public ProductRequest(Long customerId, String sku, String barcode, String name, ProductCategory category,
            String description, String unit, BigDecimal lengthCm, BigDecimal widthCm, BigDecimal heightCm) {
        this(customerId, sku, barcode, name, category, description, unit, lengthCm, widthCm, heightCm,
                null, null, null, null, null, false, null, false, null, null);
    }
}
