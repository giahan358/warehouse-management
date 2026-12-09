package com.warehouse.product.repository;

import com.warehouse.product.model.Product;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductRepository extends JpaRepository<Product, Long> {
    @Query(value = "SELECT * FROM products WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Product> findLockedById(@Param("id") Long id);

    java.util.List<Product> findAllByCustomerIdAndBarcodeIgnoreCase(Long customerId, String barcode);

    boolean existsByCustomerIdAndSkuIgnoreCase(Long customerId, String sku);

    boolean existsByCustomerIdAndSkuIgnoreCaseAndIdNot(Long customerId, String sku, Long id);

    @Query(
            value = """
                    SELECT p.id AS id,
                           p.customer_id AS customerId,
                           p.sku AS sku,
                           p.barcode AS barcode,
                           p.name AS name,
                           p.category AS category,
                           p.description AS description,
                           p.unit AS unit,
                           p.length_cm AS lengthCm,
                           p.width_cm AS widthCm,
                           p.height_cm AS heightCm,
                           (EXISTS (SELECT 1 FROM inventory si WHERE si.product_id=p.id AND (si.quantity>0 OR si.allocated_quantity>0))
                            OR EXISTS (SELECT 1 FROM inbound_receipt_items ri JOIN inbound_receipts r ON r.id=ri.receipt_id
                                       WHERE ri.product_id=p.id AND r.status IN ('SCHEDULED','RECEIVING'))
                            OR EXISTS (SELECT 1 FROM outbound_order_items oi JOIN outbound_orders o ON o.id=oi.order_id
                                       WHERE oi.product_id=p.id AND o.status IN ('PENDING','PREPARING','PACKED','IN_DELIVERY'))) AS dimensionsLocked,
                           p.volume_m3 AS volumeM3,
                           p.weight_kg AS weightKg,
                           p.units_per_pallet AS unitsPerPallet,
                           p.pallet_tiers AS palletTiers,
                           p.master_carton_description AS masterCartonDescription,
                           p.preferred_zone_id AS preferredZoneId,
                           p.track_expiry AS trackExpiry,
                           p.expiry_warning_days AS expiryWarningDays,
                           p.is_fragile AS fragile,
                           p.min_stock_quantity AS minStockQuantity,
                           p.max_stock_quantity AS maxStockQuantity,
                           p.status AS status,
                           COALESCE(i.quantity, 0) AS onHand,
                           COALESCE(i.allocated_quantity, 0) AS allocated,
                           COALESCE(i.quantity - i.allocated_quantity, 0) AS available,
                           i.expiry_date AS expiryDate,
                           CASE
                             WHEN COALESCE(i.quantity - i.allocated_quantity, 0) <= 0 THEN 'OUT_OF_STOCK'
                             WHEN i.expiry_date IS NOT NULL AND i.expiry_date <= DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY) THEN 'NEAR_EXPIRY'
                             WHEN i.quantity - i.allocated_quantity <= 100 THEN 'LOW'
                             ELSE 'SAFE'
                           END AS stockStatus
                    FROM products p
                    LEFT JOIN inventory i ON i.product_id = p.id AND i.customer_id = p.customer_id
                    WHERE (:customerId IS NULL OR p.customer_id = :customerId)
                      AND (:keyword IS NULL OR :keyword = ''
                           OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%')))
                      AND (:category IS NULL OR p.category = :category)
                      AND (:status IS NULL OR p.status = :status)
                      AND (:stockStatus IS NULL
                           OR (:stockStatus = 'OUT_OF_STOCK' AND COALESCE(i.quantity - i.allocated_quantity, 0) <= 0)
                           OR (:stockStatus = 'NEAR_EXPIRY' AND COALESCE(i.quantity - i.allocated_quantity, 0) > 0
                               AND i.expiry_date IS NOT NULL
                               AND i.expiry_date <= DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY))
                           OR (:stockStatus = 'LOW' AND COALESCE(i.quantity - i.allocated_quantity, 0) > 0
                               AND COALESCE(i.quantity - i.allocated_quantity, 0) <= 100
                               AND (i.expiry_date IS NULL OR i.expiry_date > DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY)))
                           OR (:stockStatus = 'SAFE' AND COALESCE(i.quantity - i.allocated_quantity, 0) > 100
                               AND (i.expiry_date IS NULL OR i.expiry_date > DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY))))
                    ORDER BY p.created_at DESC, p.id DESC
                    """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM products p
                    LEFT JOIN inventory i ON i.product_id = p.id AND i.customer_id = p.customer_id
                    WHERE (:customerId IS NULL OR p.customer_id = :customerId)
                      AND (:keyword IS NULL OR :keyword = ''
                           OR LOWER(p.sku) LIKE LOWER(CONCAT('%', :keyword, '%'))
                           OR LOWER(p.name) LIKE LOWER(CONCAT('%', :keyword, '%')))
                      AND (:category IS NULL OR p.category = :category)
                      AND (:status IS NULL OR p.status = :status)
                      AND (:stockStatus IS NULL
                           OR (:stockStatus = 'OUT_OF_STOCK' AND COALESCE(i.quantity - i.allocated_quantity, 0) <= 0)
                           OR (:stockStatus = 'NEAR_EXPIRY' AND COALESCE(i.quantity - i.allocated_quantity, 0) > 0
                               AND i.expiry_date IS NOT NULL
                               AND i.expiry_date <= DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY))
                           OR (:stockStatus = 'LOW' AND COALESCE(i.quantity - i.allocated_quantity, 0) > 0
                               AND COALESCE(i.quantity - i.allocated_quantity, 0) <= 100
                               AND (i.expiry_date IS NULL OR i.expiry_date > DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY)))
                           OR (:stockStatus = 'SAFE' AND COALESCE(i.quantity - i.allocated_quantity, 0) > 100
                               AND (i.expiry_date IS NULL OR i.expiry_date > DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY))))
                    """,
            nativeQuery = true)
    Page<ProductProjection> searchProducts(
            @Param("customerId") Long customerId,
            @Param("keyword") String keyword,
            @Param("category") String category,
            @Param("status") String status,
            @Param("stockStatus") String stockStatus,
            Pageable pageable);

    @Query(
            value = """
                    SELECT p.id AS id,
                           p.customer_id AS customerId,
                           p.sku AS sku,
                           p.barcode AS barcode,
                           p.name AS name,
                           p.category AS category,
                           p.description AS description,
                           p.unit AS unit,
                           p.length_cm AS lengthCm,
                           p.width_cm AS widthCm,
                           p.height_cm AS heightCm,
                           (EXISTS (SELECT 1 FROM inventory si WHERE si.product_id=p.id AND (si.quantity>0 OR si.allocated_quantity>0))
                            OR EXISTS (SELECT 1 FROM inbound_receipt_items ri JOIN inbound_receipts r ON r.id=ri.receipt_id
                                       WHERE ri.product_id=p.id AND r.status IN ('SCHEDULED','RECEIVING'))
                            OR EXISTS (SELECT 1 FROM outbound_order_items oi JOIN outbound_orders o ON o.id=oi.order_id
                                       WHERE oi.product_id=p.id AND o.status IN ('PENDING','PREPARING','PACKED','IN_DELIVERY'))) AS dimensionsLocked,
                           p.volume_m3 AS volumeM3,
                           p.weight_kg AS weightKg,
                           p.units_per_pallet AS unitsPerPallet,
                           p.pallet_tiers AS palletTiers,
                           p.master_carton_description AS masterCartonDescription,
                           p.preferred_zone_id AS preferredZoneId,
                           p.track_expiry AS trackExpiry,
                           p.expiry_warning_days AS expiryWarningDays,
                           p.is_fragile AS fragile,
                           p.min_stock_quantity AS minStockQuantity,
                           p.max_stock_quantity AS maxStockQuantity,
                           p.status AS status,
                           COALESCE(i.quantity, 0) AS onHand,
                           COALESCE(i.allocated_quantity, 0) AS allocated,
                           COALESCE(i.quantity - i.allocated_quantity, 0) AS available,
                           i.expiry_date AS expiryDate,
                           CASE
                             WHEN COALESCE(i.quantity - i.allocated_quantity, 0) <= 0 THEN 'OUT_OF_STOCK'
                             WHEN i.expiry_date IS NOT NULL AND i.expiry_date <= DATE_ADD(CURRENT_DATE, INTERVAL 20 DAY) THEN 'NEAR_EXPIRY'
                             WHEN i.quantity - i.allocated_quantity <= 100 THEN 'LOW'
                             ELSE 'SAFE'
                           END AS stockStatus
                    FROM products p
                    LEFT JOIN inventory i ON i.product_id = p.id AND i.customer_id = p.customer_id
                    WHERE p.id = :id
                    """,
            nativeQuery = true)
    Optional<ProductProjection> findProductViewById(@Param("id") Long id);

    @Query(
            value = """
                    SELECT
                      (SELECT COUNT(*) FROM inventory i
                       WHERE i.product_id = :productId
                         AND (i.quantity > 0 OR i.allocated_quantity > 0))
                      + (SELECT COUNT(*) FROM inbound_receipt_items ri
                         JOIN inbound_receipts r ON r.id = ri.receipt_id
                         WHERE ri.product_id = :productId
                           AND r.status IN ('SCHEDULED', 'RECEIVING'))
                      + (SELECT COUNT(*) FROM outbound_order_items oi
                         JOIN outbound_orders o ON o.id = oi.order_id
                         WHERE oi.product_id = :productId
                           AND o.status IN ('PENDING', 'PREPARING', 'PACKED', 'IN_DELIVERY'))
                    """,
            nativeQuery = true)
    long countActiveOperations(@Param("productId") Long productId);
}
