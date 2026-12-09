package com.warehouse.inbound.controller;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.ApiResponse;
import com.warehouse.zone.service.WarehouseZoneCapacityService;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inbound-receipts")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF')")
public class InboundPlacementController {
    private final JdbcTemplate jdbc;
    private final WarehouseZoneCapacityService zones;
    public InboundPlacementController(JdbcTemplate jdbc, WarehouseZoneCapacityService zones) {
        this.jdbc = jdbc; this.zones = zones;
    }

    @GetMapping("/{id}/location-options")
    @Transactional(readOnly = true)
    public ApiResponse<List<Map<String,Object>>> options(@PathVariable Long id) {
        var receipts = jdbc.queryForList("SELECT customer_id FROM inbound_receipts WHERE id=?", id);
        if (receipts.isEmpty()) throw new BusinessException(HttpStatus.NOT_FOUND,"RECEIPT_NOT_FOUND","Không tìm thấy phiếu nhập");
        Long customerId = ((Number) receipts.getFirst().get("customer_id")).longValue();
        var items = jdbc.queryForList("""
                SELECT i.id,i.product_id,p.preferred_zone_id,p.volume_m3 FROM inbound_receipt_items i
                JOIN products p ON p.id=i.product_id WHERE i.receipt_id=? ORDER BY i.id
                """, id);
        var result = items.stream().map(item -> {
            Long productId = ((Number) item.get("product_id")).longValue();
            Long preferred = item.get("preferred_zone_id") == null ? null : ((Number) item.get("preferred_zone_id")).longValue();
            var state = zones.placementState(customerId,productId,id);
            Map<String,Object> row = new HashMap<>();
            row.put("itemId",item.get("id")); row.put("locked",state.locked()); row.put("locationCode",state.locationCode());
            row.put("reason",state.reason()); row.put("volumeM3",item.get("volume_m3"));
            row.put("zoneId",state.locationCode() == null ? null : zones.resolveZoneId(state.locationCode(),preferred));
            row.put("options",state.locked() ? List.of() : zones.placementOptions(preferred));
            return row;
        }).toList();
        return ApiResponse.success(result,"Lấy vị trí lưu kho phù hợp thành công");
    }
}
