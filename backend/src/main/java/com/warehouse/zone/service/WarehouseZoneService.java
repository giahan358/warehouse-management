package com.warehouse.zone.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.zone.dto.ZoneRequest;
import com.warehouse.zone.dto.ZoneResponse;
import com.warehouse.zone.dto.ZoneStatusRequest;
import com.warehouse.zone.dto.ZoneUpdateRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WarehouseZoneService {
    private final JdbcTemplate jdbc;
    public WarehouseZoneService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public List<ZoneResponse> list(Boolean activeOnly, String keyword) {
        String query = keyword == null ? null : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT z.id,z.zone_code,z.name,z.status,z.capacity_m3,z.storage_condition,
                       COALESCE(SUM(i.quantity*p.volume_m3),0) AS used_m3
                FROM warehouse_zones z
                LEFT JOIN inventory i ON i.zone_id=z.id
                LEFT JOIN products p ON p.id=i.product_id
                WHERE (? = 0 OR z.status='ACTIVE')
                  AND (? IS NULL OR LOWER(z.zone_code) LIKE CONCAT('%',?,'%') OR LOWER(z.name) LIKE CONCAT('%',?,'%'))
                GROUP BY z.id,z.zone_code,z.name,z.status,z.capacity_m3,z.storage_condition
                ORDER BY z.zone_code
                """, activeOnly != null && activeOnly, query, query, query);
        return rows.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public ZoneResponse get(Long id) { return selectOne(id); }

    @Transactional
    public ZoneResponse create(ZoneRequest request, String email) {
        String code = request.zoneCode().trim().toUpperCase(Locale.ROOT);
        try {
            jdbc.update("INSERT INTO warehouse_zones(zone_code,name,capacity_m3,storage_condition,status,created_by,updated_by) VALUES(?,?,?,?, 'ACTIVE', (SELECT id FROM users WHERE LOWER(email)=LOWER(?)), (SELECT id FROM users WHERE LOWER(email)=LOWER(?)))",
                    code, request.name().trim(), request.capacityM3(), blankToNull(request.storageCondition()), email, email);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(HttpStatus.CONFLICT, "ZONE_CODE_EXISTS", "Mã zone đã tồn tại");
        }
        Long id = jdbc.queryForObject("SELECT id FROM warehouse_zones WHERE zone_code=?", Long.class, code);
        replaceCategories(id, request.allowedCategories());
        return selectOne(id);
    }

    @Transactional
    public ZoneResponse update(Long id, ZoneUpdateRequest request, String email) {
        ZoneResponse current = selectOne(id);
        if (request.capacityM3().compareTo(current.usedM3()) < 0)
            throw new BusinessException(HttpStatus.CONFLICT, "ZONE_CAPACITY_BELOW_USAGE", "Sức chứa không được thấp hơn thể tích đang sử dụng");
        jdbc.update("UPDATE warehouse_zones SET name=?,capacity_m3=?,storage_condition=?,updated_by=(SELECT id FROM users WHERE LOWER(email)=LOWER(?)) WHERE id=?",
                request.name().trim(), request.capacityM3(), blankToNull(request.storageCondition()), email, id);
        replaceCategories(id, request.allowedCategories());
        return selectOne(id);
    }

    @Transactional
    public ZoneResponse setStatus(Long id, ZoneStatusRequest request) {
        ZoneResponse zone = selectOne(id);
        if ("INACTIVE".equals(request.status()) && zone.usedM3().signum() > 0)
            throw new BusinessException(HttpStatus.CONFLICT, "ZONE_HAS_STOCK", "Không thể ngừng zone đang chứa hàng");
        jdbc.update("UPDATE warehouse_zones SET status=? WHERE id=?", request.status(), id);
        return selectOne(id);
    }

    private ZoneResponse selectOne(Long id) {
        List<Map<String,Object>> rows = jdbc.queryForList("""
                SELECT z.id,z.zone_code,z.name,z.status,z.capacity_m3,z.storage_condition,
                       COALESCE(SUM(i.quantity*p.volume_m3),0) AS used_m3
                FROM warehouse_zones z LEFT JOIN inventory i ON i.zone_id=z.id LEFT JOIN products p ON p.id=i.product_id
                WHERE z.id=? GROUP BY z.id,z.zone_code,z.name,z.status,z.capacity_m3,z.storage_condition
                """, id);
        if (rows.isEmpty()) throw new BusinessException(HttpStatus.NOT_FOUND,"ZONE_NOT_FOUND","Không tìm thấy zone");
        return toResponse(rows.get(0));
    }

    private ZoneResponse toResponse(Map<String,Object> r) {
        Long id=((Number)r.get("id")).longValue(); BigDecimal capacity=(BigDecimal)r.get("capacity_m3");
        BigDecimal used=(BigDecimal)r.get("used_m3"); BigDecimal pct=capacity.signum()==0?BigDecimal.ZERO:used.multiply(BigDecimal.valueOf(100)).divide(capacity,2,RoundingMode.HALF_UP);
        List<String> categories=jdbc.query("SELECT category FROM warehouse_zone_categories WHERE zone_id=? ORDER BY category", (rs,n)->rs.getString(1), id);
        return new ZoneResponse(id,(String)r.get("zone_code"),(String)r.get("name"),(String)r.get("status"),capacity,used,pct,(String)r.get("storage_condition"),categories);
    }

    private void replaceCategories(Long id,List<String> categories) {
        jdbc.update("DELETE FROM warehouse_zone_categories WHERE zone_id=?",id);
        if (categories != null) for(String category:categories) if(category!=null&&!category.isBlank()) jdbc.update("INSERT INTO warehouse_zone_categories(zone_id,category) VALUES(?,?)",id,category.trim().toUpperCase(Locale.ROOT));
    }
    private String blankToNull(String s){return s==null||s.isBlank()?null:s.trim();}
}
