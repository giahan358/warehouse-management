package com.warehouse.customer.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.customer.service.RentalBillingService;
import com.warehouse.security.SessionPrincipal;
import java.util.Map;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/rentals")
public class RentalController {
    private final RentalBillingService rentals;
    public RentalController(RentalBillingService rentals) { this.rentals=rentals; }
    @GetMapping("/me") @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<Map<String,Object>> mine(@AuthenticationPrincipal SessionPrincipal user) {
        return ApiResponse.success(rentals.mine(user.subject()),"Lấy hợp đồng thuê kho thành công");
    }
    @PostMapping("/me/accept") @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<Void> accept(@AuthenticationPrincipal SessionPrincipal user) {
        rentals.accept(user.subject()); return ApiResponse.success(null,"Đã xác nhận điều khoản hợp đồng");
    }
    @GetMapping("/{customerId}/next-period") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Map<String,Object>> preview(@PathVariable Long customerId) {
        return ApiResponse.success(rentals.preview(customerId),"Lấy kỳ thuê tiếp theo thành công");
    }
    @PostMapping("/me/reserve") @PreAuthorize("hasRole('CUSTOMER')")
    public ApiResponse<Void> reserve(@AuthenticationPrincipal SessionPrincipal user) {
        rentals.reserveAgain(user.subject()); return ApiResponse.success(null,"Đã giữ chỗ và lập lại hóa đơn kỳ đầu");
    }
    @PostMapping("/{customerId}/invoices") @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Long> issue(@PathVariable Long customerId,@jakarta.validation.Valid @RequestBody IssueRequest request) {
        return ApiResponse.success(rentals.issueNext(customerId,request.periodStart()),"Đã phát hành hóa đơn thuê kho");
    }
    public record IssueRequest(@jakarta.validation.constraints.NotNull java.time.LocalDate periodStart) {}
}
