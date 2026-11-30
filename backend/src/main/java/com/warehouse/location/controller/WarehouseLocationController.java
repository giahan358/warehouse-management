package com.warehouse.location.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.location.service.WarehouseLocationService;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/warehouse-locations")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF')")
public class WarehouseLocationController {
    private final WarehouseLocationService service;

    public WarehouseLocationController(WarehouseLocationService service) {
        this.service = service;
    }

    @GetMapping
    public ApiResponse<List<Map<String, Object>>> list(
            @RequestParam(required = false, defaultValue = "true") Boolean activeOnly) {
        return ApiResponse.success(service.list(activeOnly), "Lấy danh sách vị trí kho thành công");
    }
}
