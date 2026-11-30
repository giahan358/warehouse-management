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
                    "Vị trí BIN/Rack không tồn tại hoặc đã ngừng sử dụng");
    }

    public void ensureCapacity(Long zoneId,BigDecimal additionalVolume){
        if(zoneId==null||additionalVolume==null||additionalVolume.signum()<=0)return;
        List<Map<String,Object>> zones=jdbc.queryForList("SELECT status,capacity_m3 FROM warehouse_zones WHERE id=? FOR UPDATE",zoneId);
        if(zones.isEmpty())throw new BusinessException(HttpStatus.NOT_FOUND,"ZONE_NOT_FOUND","Không tìm thấy zone được chọn cho hàng nhập");
        Map<String,Object> zone=zones.get(0);
        if(!"ACTIVE".equals(zone.get("status")))throw new BusinessException(HttpStatus.CONFLICT,"ZONE_INACTIVE","Zone chứa hàng đang ngừng hoạt động");
        BigDecimal used=jdbc.queryForObject("SELECT COALESCE(SUM(i.quantity*p.volume_m3),0) FROM inventory i JOIN products p ON p.id=i.product_id WHERE i.zone_id=?",BigDecimal.class,zoneId);
        if(used.add(additionalVolume).compareTo((BigDecimal)zone.get("capacity_m3"))>0)throw new BusinessException(HttpStatus.CONFLICT,"ZONE_CAPACITY_EXCEEDED","Zone không đủ sức chứa cho số hàng nhập");
    }
}
