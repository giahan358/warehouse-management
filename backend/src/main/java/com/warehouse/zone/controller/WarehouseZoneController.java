package com.warehouse.zone.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.zone.dto.ZoneRequest;
import com.warehouse.zone.dto.ZoneResponse;
import com.warehouse.zone.dto.ZoneStatusRequest;
import com.warehouse.zone.dto.ZoneUpdateRequest;
import com.warehouse.zone.service.WarehouseZoneService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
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
@RequestMapping("/api/v1/warehouse-zones")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF')")
public class WarehouseZoneController {
    private final WarehouseZoneService service;
    public WarehouseZoneController(WarehouseZoneService service){this.service=service;}
    @GetMapping public ApiResponse<List<ZoneResponse>> list(@RequestParam(required=false) Boolean activeOnly,@RequestParam(required=false) String keyword){return ApiResponse.success(service.list(activeOnly,keyword),"Lấy danh sách zone thành công");}
    @GetMapping("/{id}") public ApiResponse<ZoneResponse> get(@PathVariable Long id){return ApiResponse.success(service.get(id),"Lấy zone thành công");}
    @PostMapping @PreAuthorize("hasRole('ADMIN')") public ApiResponse<ZoneResponse> create(@Valid @RequestBody ZoneRequest request,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.create(request,user.getSubject()),"Tạo zone thành công");}
    @PutMapping("/{id}") @PreAuthorize("hasRole('ADMIN')") public ApiResponse<ZoneResponse> update(@PathVariable Long id,@Valid @RequestBody ZoneUpdateRequest request,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.update(id,request,user.getSubject()),"Cập nhật zone thành công");}
    @PatchMapping("/{id}/status") @PreAuthorize("hasRole('ADMIN')") public ApiResponse<ZoneResponse> status(@PathVariable Long id,@Valid @RequestBody ZoneStatusRequest request){return ApiResponse.success(service.setStatus(id,request),"Cập nhật trạng thái zone thành công");}
}
