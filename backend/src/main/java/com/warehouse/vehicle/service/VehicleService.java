package com.warehouse.vehicle.service;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.vehicle.dto.VehicleRequest;
import com.warehouse.vehicle.dto.VehicleResponse;
import com.warehouse.vehicle.dto.VehicleStatusRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class VehicleService {
    private final JdbcTemplate jdbc;

    public VehicleService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public List<VehicleResponse> list(Boolean activeOnly, String keyword) {
        String query = keyword == null || keyword.isBlank() ? null : keyword.trim().toLowerCase(Locale.ROOT);
        return jdbc.query("""
                SELECT id, plate_number, vehicle_type, carrier_name, capacity_tons, status
                FROM transport_vehicles
                WHERE (? = 0 OR status = 'ACTIVE')
                  AND (? IS NULL OR LOWER(plate_number) LIKE CONCAT('%',?,'%')
                       OR LOWER(vehicle_type) LIKE CONCAT('%',?,'%')
                       OR LOWER(carrier_name) LIKE CONCAT('%',?,'%'))
                ORDER BY status = 'ACTIVE' DESC, plate_number
                """, (rs, row) -> new VehicleResponse(rs.getLong("id"), rs.getString("plate_number"),
                rs.getString("vehicle_type"), rs.getString("carrier_name"), rs.getBigDecimal("capacity_tons"),
                rs.getString("status")), activeOnly != null && activeOnly, query, query, query, query);
    }

    @Transactional(readOnly = true)
    public VehicleResponse getActive(Long id) {
        List<VehicleResponse> rows = jdbc.query("""
                SELECT id, plate_number, vehicle_type, carrier_name, capacity_tons, status
                FROM transport_vehicles WHERE id = ? AND status = 'ACTIVE'
                """, (rs, row) -> new VehicleResponse(rs.getLong("id"), rs.getString("plate_number"),
                rs.getString("vehicle_type"), rs.getString("carrier_name"), rs.getBigDecimal("capacity_tons"),
                rs.getString("status")), id);
        if (rows.isEmpty()) throw new BusinessException(HttpStatus.CONFLICT, "VEHICLE_UNAVAILABLE", "Xe không tồn tại hoặc đã ngừng hoạt động");
        return rows.getFirst();
    }

    @Transactional
    public VehicleResponse create(VehicleRequest request) {
        String plate = request.plateNumber().trim().toUpperCase(Locale.ROOT);
        try {
            jdbc.update("INSERT INTO transport_vehicles(plate_number,vehicle_type,carrier_name,capacity_tons,status) VALUES(?,?,?,?, 'ACTIVE')",
                    plate, request.vehicleType().trim(), request.carrierName().trim(), request.capacityTons());
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(HttpStatus.CONFLICT, "VEHICLE_PLATE_EXISTS", "Biển số xe đã có trong danh mục");
        }
        Long id = jdbc.queryForObject("SELECT id FROM transport_vehicles WHERE plate_number = ?", Long.class, plate);
        return selectOne(id);
    }

    @Transactional
    public VehicleResponse update(Long id, VehicleRequest request) {
        selectOne(id);
        String plate = request.plateNumber().trim().toUpperCase(Locale.ROOT);
        try {
            jdbc.update("UPDATE transport_vehicles SET plate_number=?, vehicle_type=?, carrier_name=?, capacity_tons=? WHERE id=?",
                    plate, request.vehicleType().trim(), request.carrierName().trim(), request.capacityTons(), id);
        } catch (DuplicateKeyException ex) {
            throw new BusinessException(HttpStatus.CONFLICT, "VEHICLE_PLATE_EXISTS", "Biển số xe đã có trong danh mục");
        }
        return selectOne(id);
    }

    @Transactional
    public VehicleResponse setStatus(Long id, VehicleStatusRequest request) {
        selectOne(id);
        if ("INACTIVE".equals(request.status())) {
            Integer activeReceipts = jdbc.queryForObject("SELECT COUNT(*) FROM inbound_receipts WHERE vehicle_id=? AND status IN ('SCHEDULED','RECEIVING')", Integer.class, id);
            if (activeReceipts != null && activeReceipts > 0)
                throw new BusinessException(HttpStatus.CONFLICT, "VEHICLE_HAS_ACTIVE_RECEIPTS", "Không thể ngừng xe đang gắn với phiếu nhập đang hoạt động");
        }
        jdbc.update("UPDATE transport_vehicles SET status=? WHERE id=?", request.status(), id);
        return selectOne(id);
    }

    private VehicleResponse selectOne(Long id) {
        return jdbc.query("SELECT id,plate_number,vehicle_type,carrier_name,capacity_tons,status FROM transport_vehicles WHERE id=?",
                (rs, row) -> new VehicleResponse(rs.getLong("id"), rs.getString("plate_number"), rs.getString("vehicle_type"),
                        rs.getString("carrier_name"), rs.getBigDecimal("capacity_tons"), rs.getString("status")), id)
                .stream().findFirst().orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "VEHICLE_NOT_FOUND", "Không tìm thấy xe trong danh mục"));
    }
}
