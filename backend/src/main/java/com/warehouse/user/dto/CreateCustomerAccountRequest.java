package com.warehouse.user.dto;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.security.PasswordPolicy;
import jakarta.validation.constraints.*;

public record CreateCustomerAccountRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 8, max = 72)
        @Pattern(regexp = PasswordPolicy.CHARACTER_PATTERN, message = PasswordPolicy.CHARACTER_MESSAGE) String password,
        @NotBlank @Size(max = 200) String businessName,
        @NotBlank @Size(max = 20) String phone,
        @NotBlank @Size(max = 500) String address,
        @NotBlank @Pattern(regexp = "\\d{10}(-?\\d{3})?", message = "Mã số thuế gồm 10 hoặc 13 số") String taxCode,
        @NotNull ServicePackage servicePackage) {}
