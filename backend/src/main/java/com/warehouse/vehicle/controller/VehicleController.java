package com.warehouse.vehicle.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.vehicle.dto.VehicleRequest;
import com.warehouse.vehicle.dto.VehicleResponse;
import com.warehouse.vehicle.dto.VehicleStatusRequest;
import com.warehouse.vehicle.service.VehicleService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/vehicles")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF','CUSTOMER')")
public class VehicleController {
    private final VehicleService service;
    public VehicleController(VehicleService service) { this.service = service; }

    @GetMapping
    public ApiResponse<List<VehicleResponse>> list(@RequestParam(required = false, defaultValue = "true") Boolean activeOnly,
            @RequestParam(required = false) String keyword) {
        return ApiResponse.success(service.list(activeOnly, keyword), "Lấy danh sách xe thành công");
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<VehicleResponse> create(@Valid @RequestBody VehicleRequest request) {
        return ApiResponse.success(service.create(request), "Thêm xe vào danh mục thành công");
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<VehicleResponse> update(@PathVariable Long id, @Valid @RequestBody VehicleRequest request) {
        return ApiResponse.success(service.update(id, request), "Cập nhật phương tiện thành công");
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<VehicleResponse> setStatus(@PathVariable Long id, @Valid @RequestBody VehicleStatusRequest request) {
        return ApiResponse.success(service.setStatus(id, request), "Cập nhật trạng thái phương tiện thành công");
    }
}
