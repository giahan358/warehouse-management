package com.warehouse.tariff.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.common.response.PageResponse;
import com.warehouse.security.SessionPrincipal;
import com.warehouse.tariff.dto.TariffRequest;
import com.warehouse.tariff.dto.TariffStatusRequest;
import com.warehouse.tariff.service.TariffService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.Map;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/service-tariffs")
@PreAuthorize("hasRole('ADMIN')")
public class TariffController {
    private final TariffService service;
    public TariffController(TariffService service){this.service=service;}
    @GetMapping public ApiResponse<PageResponse<Map<String,Object>>> list(@RequestParam(required=false) String serviceType,@RequestParam(required=false) String servicePackage,@RequestParam(required=false) String status,@RequestParam(required=false) LocalDate effectiveOn,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size){return ApiResponse.success(service.list(serviceType,servicePackage,status,effectiveOn,page,size),"Lấy biểu phí thành công");}
    @GetMapping("/{id}") public ApiResponse<Map<String,Object>> get(@PathVariable Long id){return ApiResponse.success(service.get(id),"Lấy chi tiết biểu phí thành công");}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) public ApiResponse<Map<String,Object>> create(@Valid @RequestBody TariffRequest req,@AuthenticationPrincipal SessionPrincipal actor){return ApiResponse.success(service.create(req,actor.getSubject()),"Tạo biểu phí thành công");}
    @PutMapping("/{id}") public ApiResponse<Map<String,Object>> update(@PathVariable Long id,@Valid @RequestBody TariffRequest req){return ApiResponse.success(service.update(id,req),"Cập nhật biểu phí thành công");}
    @PatchMapping("/{id}/status") public ApiResponse<Map<String,Object>> status(@PathVariable Long id,@Valid @RequestBody TariffStatusRequest req){return ApiResponse.success(service.status(id,req),"Cập nhật trạng thái biểu phí thành công");}
}
