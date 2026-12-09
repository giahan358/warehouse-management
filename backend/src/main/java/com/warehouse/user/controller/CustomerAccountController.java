package com.warehouse.user.controller;

import com.warehouse.common.response.ApiResponse;
import com.warehouse.user.dto.CreateCustomerAccountRequest;
import com.warehouse.user.service.CustomerAccountService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/users/customer-accounts")
@PreAuthorize("hasRole('ADMIN')")
public class CustomerAccountController {
    private final CustomerAccountService service;

    public CustomerAccountController(CustomerAccountService service) { this.service = service; }

    @PostMapping
    public ApiResponse<CustomerAccountService.Result> create(@Valid @RequestBody CreateCustomerAccountRequest request) {
        return ApiResponse.success(service.create(request), "Đã tạo tài khoản và hồ sơ doanh nghiệp");
    }
}
