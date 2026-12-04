package com.warehouse.product.repository;

import java.math.BigDecimal;
import java.time.LocalDate;

public interface ProductProjection {
    Long getId();

    Long getCustomerId();

    String getSku();

    String getBarcode();

    String getName();

    String getCategory();

    String getDescription();

    String getUnit();

    BigDecimal getLengthCm();

    BigDecimal getWidthCm();

    BigDecimal getHeightCm();
    Integer getDimensionsLocked();

    BigDecimal getVolumeM3();

    BigDecimal getWeightKg();
    Integer getUnitsPerPallet();
    Short getPalletTiers();
    String getMasterCartonDescription();
    Long getPreferredZoneId();
    Boolean getTrackExpiry();
    Short getExpiryWarningDays();
    Boolean getFragile();
    BigDecimal getMinStockQuantity();
    BigDecimal getMaxStockQuantity();

    String getStatus();

    BigDecimal getOnHand();

    BigDecimal getAllocated();

    BigDecimal getAvailable();

    LocalDate getExpiryDate();

    String getStockStatus();
}
