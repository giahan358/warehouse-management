package com.warehouse.inventory.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.common.response.PageResponse;
import com.warehouse.inventory.dto.AuditStatusRequest;
import com.warehouse.inventory.dto.CountInventoryAuditItemRequest;
import com.warehouse.inventory.dto.CreateInventoryAuditRequest;
import com.warehouse.inventory.service.InventoryAuditService;
import com.warehouse.security.SessionPrincipal;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory-audits")
@PreAuthorize("hasAnyRole('ADMIN','WAREHOUSE_STAFF')")
public class InventoryAuditController {
    private final InventoryAuditService service;
    public InventoryAuditController(InventoryAuditService service){this.service=service;}
    @GetMapping public ApiResponse<PageResponse<Map<String,Object>>> list(@RequestParam(required=false)String status,@RequestParam(required=false)Long zoneId,@RequestParam(required=false)String keyword,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="20")int size){return ApiResponse.success(service.list(status,zoneId,keyword,page,size),"Lấy danh sách phiếu kiểm kê thành công");}
    @PostMapping @PreAuthorize("hasRole('ADMIN')") public ApiResponse<Map<String,Object>> create(@Valid @RequestBody CreateInventoryAuditRequest request,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.create(request,Long.valueOf(user.getSubject())),"Tạo phiếu kiểm kê thành công");}
    @GetMapping("/{id}") public ApiResponse<Map<String,Object>> get(@PathVariable Long id){return ApiResponse.success(service.get(id),"Lấy chi tiết phiếu kiểm kê thành công");}
    @PatchMapping("/{id}/start") public ApiResponse<Map<String,Object>> start(@PathVariable Long id,@RequestBody(required=false)Map<String,Long> body){return ApiResponse.success(service.start(id,body==null?null:body.get("assigneeId")),"Bắt đầu kiểm kê thành công");}
    @PutMapping("/{id}/items/{itemId}/count") public ApiResponse<Map<String,Object>> count(@PathVariable Long id,@PathVariable Long itemId,@Valid @RequestBody CountInventoryAuditItemRequest request,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.count(id,itemId,request,Long.valueOf(user.getSubject())),"Lưu số đếm thành công");}
    @PostMapping("/{id}/confirm") @PreAuthorize("hasRole('ADMIN')") public ApiResponse<Map<String,Object>> confirm(@PathVariable Long id,@RequestBody(required=false)AuditStatusRequest request,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.confirm(id,request,Long.valueOf(user.getSubject())),"Xác nhận kiểm kê và cập nhật tồn thành công");}
    @PatchMapping("/{id}/cancel") @PreAuthorize("hasRole('ADMIN')") public ApiResponse<Map<String,Object>> cancel(@PathVariable Long id,@RequestBody(required=false)AuditStatusRequest request,@AuthenticationPrincipal SessionPrincipal user){return ApiResponse.success(service.cancel(id,request,Long.valueOf(user.getSubject())),"Hủy phiếu kiểm kê thành công");}
}
