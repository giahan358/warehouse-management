package com.warehouse.customer.controller;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.response.ApiResponse;
import com.warehouse.customer.dto.RequestServicePlanChangeRequest;
import com.warehouse.customer.service.CustomerPlanChangeService;
import com.warehouse.security.SessionPrincipal;
import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/service-plan-change-requests")
public class CustomerPlanChangeController {
    private final CustomerPlanChangeService service;

    public CustomerPlanChangeController(CustomerPlanChangeService service) {
        this.service = service;
    }

    @PostMapping("/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<Map<String, Object>> request(@AuthenticationPrincipal SessionPrincipal user,
            @Valid @RequestBody RequestServicePlanChangeRequest request) {
        return ApiResponse.success(service.requestUpgrade(user.getSubject(), request.servicePackage()),
                "Đã gửi yêu cầu nâng gói cho Admin duyệt");
    }

    @GetMapping("/mine")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<List<Map<String, Object>>> mine(@AuthenticationPrincipal SessionPrincipal user) {
        return ApiResponse.success(service.mine(user.getSubject()), "Lấy yêu cầu đổi gói thành công");
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<Map<String, Object>>> pending() {
        return ApiResponse.success(service.pending(), "Lấy yêu cầu đổi gói chờ duyệt thành công");
    }

    @PatchMapping("/{requestId}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Map<String, Object>> decide(@PathVariable Long requestId,
            @RequestBody Map<String, String> body, @AuthenticationPrincipal SessionPrincipal user) {
        return ApiResponse.success(service.decide(requestId, body.get("decision"), user.getSubject()),
                "Đã cập nhật yêu cầu đổi gói");
    }
}
