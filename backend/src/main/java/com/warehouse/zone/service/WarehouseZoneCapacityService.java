package com.warehouse.zone.service;

import com.warehouse.common.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class WarehouseZoneCapacityService {
    private final JdbcTemplate jdbc;
    public WarehouseZoneCapacityService(JdbcTemplate jdbc){this.jdbc=jdbc;}

    public PlacementState placementState(Long customerId, Long productId, Long receiptId) {
        var stock = jdbc.queryForList("SELECT location_code,quantity,allocated_quantity FROM inventory WHERE customer_id=? AND product_id=?", customerId, productId);
        String oldLocation = stock.isEmpty() ? null : (String) stock.getFirst().get("location_code");
        if (!stock.isEmpty() && (((BigDecimal) stock.getFirst().get("quantity")).signum() > 0
                || ((BigDecimal) stock.getFirst().get("allocated_quantity")).signum() > 0)) {
            return new PlacementState(true, oldLocation, "Vị trí cố định theo tồn kho hiện tại");
        }
        var pending = jdbc.queryForList("""
                SELECT i.location_code FROM inbound_receipt_items i JOIN inbound_receipts r ON r.id=i.receipt_id
                WHERE r.customer_id=? AND i.product_id=? AND r.id<? AND r.status IN ('SCHEDULED','RECEIVING')
                ORDER BY r.id,i.id
                """, customerId, productId, receiptId);
        if (!pending.isEmpty()) {
            String reservedLocation = pending.stream().map(row -> (String) row.get("location_code"))
                    .filter(code -> code != null && !code.isBlank()).findFirst().orElse(oldLocation);
            return new PlacementState(true, reservedLocation, "SKU còn phiếu nhập khác đang xử lý; cần hoàn tất phiếu đó trước khi đổi vị trí");
        }
        Integer outbound = jdbc.queryForObject("""
                SELECT COUNT(*) FROM outbound_order_items i JOIN outbound_orders o ON o.id=i.order_id
                WHERE o.customer_id=? AND i.product_id=? AND o.status IN ('PENDING','PREPARING','PACKED','IN_DELIVERY')
                """, Integer.class, customerId, productId);
        if (outbound != null && outbound > 0) return new PlacementState(true, oldLocation, "SKU còn phiếu xuất đang xử lý");
        return new PlacementState(false, null, "Chọn vị trí lưu kho");
    }

    public Long validatePlacement(String locationCode, Long preferredZoneId) {
        ensureLocationActive(locationCode);
        var rows = jdbc.queryForList("SELECT zone_id FROM warehouse_locations WHERE location_code=?", locationCode);
        if (rows.isEmpty()) throw new BusinessException(HttpStatus.CONFLICT, "RECEIPT_LOCATION_REQUIRED", "Vui lòng chọn vị trí BIN/Rack");
        Long zoneId = ((Number) rows.getFirst().get("zone_id")).longValue();
        if (preferredZoneId != null && !preferredZoneId.equals(zoneId))
            throw new BusinessException(HttpStatus.CONFLICT, "PRODUCT_LOCATION_ZONE_MISMATCH", "BIN/Rack phải thuộc zone phù hợp đã chọn cho sản phẩm");
        return zoneId;
    }

    public List<Map<String,Object>> placementOptions(Long preferredZoneId) {
        return jdbc.queryForList("""
                SELECT l.location_code AS locationCode,l.zone_id AS zoneId,z.name AS zoneName,
                       GREATEST(z.capacity_m3-COALESCE((SELECT SUM(i.quantity*p.volume_m3)
                         FROM inventory i JOIN products p ON p.id=i.product_id WHERE i.zone_id=z.id),0),0) AS availableVolumeM3
                FROM warehouse_locations l JOIN warehouse_zones z ON z.id=l.zone_id
                WHERE l.status='ACTIVE' AND z.status='ACTIVE' AND (? IS NULL OR z.id=?) ORDER BY l.location_code
                """, preferredZoneId, preferredZoneId);
    }

    public record PlacementState(boolean locked, String locationCode, String reason) {}

    public Long resolveZoneId(String locationCode,Long preferredZoneId){
        if(locationCode!=null&&locationCode.matches("(?i)^Z[A-Z]-.*")){
            String code=locationCode.substring(1,2).toUpperCase();
            List<Map<String,Object>> rows=jdbc.queryForList("SELECT id FROM warehouse_zones WHERE zone_code=?",code);
            if(!rows.isEmpty())return ((Number)rows.get(0).get("id")).longValue();
        }
        return preferredZoneId;
    }

    public void ensureLocationActive(String locationCode) {
        if (locationCode == null) return;
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*)
                FROM warehouse_locations l
                JOIN warehouse_zones z ON z.id=l.zone_id
                WHERE l.location_code=? AND l.status='ACTIVE' AND z.status='ACTIVE'
                """, Integer.class, locationCode);
        if (count == null || count == 0)
            throw new BusinessException(HttpStatus.BAD_REQUEST,"WAREHOUSE_LOCATION_UNAVAILABLE",
                    "Vị trí BIN/Rack " + locationCode + " không có trong danh mục hoặc vị trí/zone đã ngừng sử dụng");
    }

    public void ensureCapacity(Long zoneId,BigDecimal additionalVolume){
        ensureCapacity(zoneId, additionalVolume, BigDecimal.ZERO);
    }

    public void ensureCapacity(Long zoneId, BigDecimal additionalVolume, BigDecimal alreadyPlanned) {
        if(zoneId==null||additionalVolume==null||additionalVolume.signum()<=0)return;
        List<Map<String,Object>> zones=jdbc.queryForList("SELECT status,capacity_m3 FROM warehouse_zones WHERE id=? FOR UPDATE",zoneId);
        if(zones.isEmpty())throw new BusinessException(HttpStatus.NOT_FOUND,"ZONE_NOT_FOUND","Không tìm thấy zone được chọn cho hàng nhập");
        Map<String,Object> zone=zones.get(0);
        if(!"ACTIVE".equals(zone.get("status")))throw new BusinessException(HttpStatus.CONFLICT,"ZONE_INACTIVE","Zone chứa hàng đang ngừng hoạt động");
        BigDecimal used=jdbc.queryForObject("SELECT COALESCE(SUM(i.quantity*p.volume_m3),0) FROM inventory i JOIN products p ON p.id=i.product_id WHERE i.zone_id=?",BigDecimal.class,zoneId);
        BigDecimal planned = alreadyPlanned == null ? BigDecimal.ZERO : alreadyPlanned;
        if(used.add(planned).add(additionalVolume).compareTo((BigDecimal)zone.get("capacity_m3"))>0)throw new BusinessException(HttpStatus.CONFLICT,"ZONE_CAPACITY_EXCEEDED","Zone không đủ sức chứa cho số hàng nhập");
    }

    public LocationAssignment assignAutomaticLocation(
            Long preferredZoneId,
            BigDecimal requiredVolume,
            Map<Long, BigDecimal> plannedVolumeByZone,
            Map<String, Integer> plannedItemsByLocation,
            boolean enforceCapacity) {
        String zonesSql = """
                SELECT z.id, z.zone_code
                FROM warehouse_zones z
                WHERE z.status='ACTIVE'
                  AND EXISTS (SELECT 1 FROM warehouse_locations l WHERE l.zone_id=z.id AND l.status='ACTIVE')
                """;
        List<Map<String,Object>> zones = preferredZoneId == null
                ? jdbc.queryForList(zonesSql + " ORDER BY z.zone_code" + (enforceCapacity ? " FOR UPDATE" : ""))
                : jdbc.queryForList(zonesSql + " AND z.id=? ORDER BY z.zone_code" + (enforceCapacity ? " FOR UPDATE" : ""), preferredZoneId);
        if (zones.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "WAREHOUSE_LOCATION_UNAVAILABLE",
                    "Không có BIN/Rack đang hoạt động trong zone phù hợp để tự động phân bổ hàng nhập");
        }

        BigDecimal volume = requiredVolume == null ? BigDecimal.ZERO : requiredVolume;
        for (Map<String,Object> zone : zones) {
            Long zoneId = ((Number) zone.get("id")).longValue();
            if (enforceCapacity && !hasCapacity(zoneId, volume, plannedVolumeByZone.get(zoneId))) continue;

            List<Map<String,Object>> locations = jdbc.queryForList("""
                    SELECT l.location_code AS locationCode,
                           (SELECT COUNT(*) FROM inventory i
                            WHERE i.location_code COLLATE utf8mb4_unicode_ci
                                = l.location_code COLLATE utf8mb4_unicode_ci) AS occupiedItems
                    FROM warehouse_locations l
                    WHERE l.zone_id=? AND l.status='ACTIVE'
                    ORDER BY occupiedItems, l.location_code
                    """, zoneId);
            String locationCode = locations.stream()
                    .min((left, right) -> Integer.compare(
                            ((Number) left.get("occupiedItems")).intValue()
                                    + plannedItemsByLocation.getOrDefault((String) left.get("locationCode"), 0),
                            ((Number) right.get("occupiedItems")).intValue()
                                    + plannedItemsByLocation.getOrDefault((String) right.get("locationCode"), 0)))
                    .map(row -> (String) row.get("locationCode"))
                    .orElse(null);
            if (locationCode == null) continue;

            return new LocationAssignment(locationCode, zoneId);
        }

        throw new BusinessException(HttpStatus.CONFLICT, "ZONE_CAPACITY_EXCEEDED",
                "Không còn zone phù hợp đủ sức chứa để tự động phân bổ hàng nhập");
    }

    private boolean hasCapacity(Long zoneId, BigDecimal additionalVolume, BigDecimal alreadyPlanned) {
        List<Map<String,Object>> zones = jdbc.queryForList(
                "SELECT status,capacity_m3 FROM warehouse_zones WHERE id=? FOR UPDATE", zoneId);
        if (zones.isEmpty() || !"ACTIVE".equals(zones.get(0).get("status"))) return false;
        BigDecimal used = jdbc.queryForObject(
                "SELECT COALESCE(SUM(i.quantity*p.volume_m3),0) FROM inventory i JOIN products p ON p.id=i.product_id WHERE i.zone_id=?",
                BigDecimal.class, zoneId);
        BigDecimal planned = alreadyPlanned == null ? BigDecimal.ZERO : alreadyPlanned;
        BigDecimal usedVolume = used == null ? BigDecimal.ZERO : used;
        return usedVolume.add(planned).add(additionalVolume)
                .compareTo((BigDecimal) zones.get(0).get("capacity_m3")) <= 0;
    }

    public record LocationAssignment(String locationCode, Long zoneId) {
    }
}
