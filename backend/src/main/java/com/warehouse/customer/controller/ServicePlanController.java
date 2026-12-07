package com.warehouse.customer.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.customer.dto.ServicePlanResponse;
import com.warehouse.customer.service.ServicePlanService;
import com.warehouse.security.SessionPrincipal;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/service-plans")
@PreAuthorize("hasAnyRole('ADMIN','CUSTOMER')")
public class ServicePlanController {
    private final ServicePlanService service;
    public ServicePlanController(ServicePlanService service) { this.service = service; }
    @GetMapping
    @PreAuthorize("permitAll()")
    public ApiResponse<List<ServicePlanResponse>> list() { return ApiResponse.success(service.list(), "Lấy thông tin gói dịch vụ thành công"); }
    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<ServicePlanService.Subscription> mine(@AuthenticationPrincipal SessionPrincipal user) {
        return ApiResponse.success(service.mine(user.getSubject()), "Lấy gói dịch vụ của bạn thành công");
    }
    @GetMapping("/billing/{customerId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<ServicePlanResponse> billing(
            @org.springframework.web.bind.annotation.PathVariable Long customerId,
            @org.springframework.web.bind.annotation.RequestParam java.time.LocalDate date) {
        return ApiResponse.success(service.forBilling(customerId, date), "Lấy gói áp dụng cho kỳ cước thành công");
    }
}
