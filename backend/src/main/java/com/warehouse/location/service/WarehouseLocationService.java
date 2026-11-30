package com.warehouse.location.service;

import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WarehouseLocationService {
    private final JdbcTemplate jdbc;

    public WarehouseLocationService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> list(Boolean activeOnly) {
        return jdbc.queryForList("""
                SELECT l.id, l.location_code AS locationCode, l.zone_id AS zoneId,
                       z.zone_code AS zoneCode, z.name AS zoneName,
                       l.rack_code AS rackCode, l.shelf_code AS shelfCode, l.bin_code AS binCode,
                       l.status
                FROM warehouse_locations l
                JOIN warehouse_zones z ON z.id=l.zone_id
                WHERE (? = 0 OR (l.status='ACTIVE' AND z.status='ACTIVE'))
                ORDER BY z.zone_code, l.rack_code, l.shelf_code, l.bin_code
                """, activeOnly != null && activeOnly);
    }

}
