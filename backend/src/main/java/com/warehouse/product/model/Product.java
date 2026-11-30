package com.warehouse.product.model;

import com.warehouse.common.enums.ProductCategory;
import com.warehouse.common.enums.ProductStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "products")
public class Product {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(nullable = false, length = 100)
    private String sku;

    @Column(length = 50)
    private String barcode;

    @Column(nullable = false, length = 200)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private ProductCategory category;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(nullable = false, length = 30)
    private String unit;

    @Column(name = "length_cm", precision = 8, scale = 2)
    private BigDecimal lengthCm;

    @Column(name = "width_cm", precision = 8, scale = 2)
    private BigDecimal widthCm;

    @Column(name = "height_cm", precision = 8, scale = 2)
    private BigDecimal heightCm;

    @Column(name = "volume_m3", precision = 12, scale = 6)
    private BigDecimal volumeM3;

    @Column(name = "weight_kg", precision = 10, scale = 3)
    private BigDecimal weightKg;

    @Column(name = "units_per_pallet")
    private Integer unitsPerPallet;

    @Column(name = "pallet_tiers")
    private Short palletTiers;

    @Column(name = "master_carton_description", length = 255)
    private String masterCartonDescription;

    @Column(name = "preferred_zone_id")
    private Long preferredZoneId;

    @Column(name = "track_expiry", nullable = false)
    private boolean trackExpiry;

    @Column(name = "expiry_warning_days")
    private Short expiryWarningDays;

    @Column(name = "is_fragile", nullable = false)
    private boolean fragile;

    @Column(name = "min_stock_quantity", precision = 12, scale = 3)
    private BigDecimal minStockQuantity;

    @Column(name = "max_stock_quantity", precision = 12, scale = 3)
    private BigDecimal maxStockQuantity;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductStatus status = ProductStatus.ACTIVE;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    public Long getId() {
        return id;
    }

    public Long getCustomerId() {
        return customerId;
    }

    public void setCustomerId(Long customerId) {
        this.customerId = customerId;
    }

    public String getSku() {
        return sku;
    }

    public void setSku(String sku) {
        this.sku = sku;
    }

    public String getBarcode() {
        return barcode;
    }

    public void setBarcode(String barcode) {
        this.barcode = barcode;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public ProductCategory getCategory() {
        return category;
    }

    public void setCategory(ProductCategory category) {
        this.category = category;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public BigDecimal getLengthCm() {
        return lengthCm;
    }

    public void setLengthCm(BigDecimal lengthCm) {
        this.lengthCm = lengthCm;
    }

    public BigDecimal getWidthCm() {
        return widthCm;
    }

    public void setWidthCm(BigDecimal widthCm) {
        this.widthCm = widthCm;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(BigDecimal heightCm) {
        this.heightCm = heightCm;
    }

    public BigDecimal getVolumeM3() {
        return volumeM3;
    }

    public void setVolumeM3(BigDecimal volumeM3) {
        this.volumeM3 = volumeM3;
    }

    public BigDecimal getWeightKg() { return weightKg; }
    public void setWeightKg(BigDecimal weightKg) { this.weightKg = weightKg; }
    public Integer getUnitsPerPallet() { return unitsPerPallet; }
    public void setUnitsPerPallet(Integer unitsPerPallet) { this.unitsPerPallet = unitsPerPallet; }
    public Short getPalletTiers() { return palletTiers; }
    public void setPalletTiers(Short palletTiers) { this.palletTiers = palletTiers; }
    public String getMasterCartonDescription() { return masterCartonDescription; }
    public void setMasterCartonDescription(String masterCartonDescription) { this.masterCartonDescription = masterCartonDescription; }
    public Long getPreferredZoneId() { return preferredZoneId; }
    public void setPreferredZoneId(Long preferredZoneId) { this.preferredZoneId = preferredZoneId; }
    public boolean isTrackExpiry() { return trackExpiry; }
    public void setTrackExpiry(boolean trackExpiry) { this.trackExpiry = trackExpiry; }
    public Short getExpiryWarningDays() { return expiryWarningDays; }
    public void setExpiryWarningDays(Short expiryWarningDays) { this.expiryWarningDays = expiryWarningDays; }
    public boolean isFragile() { return fragile; }
    public void setFragile(boolean fragile) { this.fragile = fragile; }
    public BigDecimal getMinStockQuantity() { return minStockQuantity; }
    public void setMinStockQuantity(BigDecimal minStockQuantity) { this.minStockQuantity = minStockQuantity; }
    public BigDecimal getMaxStockQuantity() { return maxStockQuantity; }
    public void setMaxStockQuantity(BigDecimal maxStockQuantity) { this.maxStockQuantity = maxStockQuantity; }

    public ProductStatus getStatus() {
        return status;
    }

    public void setStatus(ProductStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
