package com.warehouse.user.dto;

import com.warehouse.common.enums.UserRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import com.warehouse.security.PasswordPolicy;

public record CreateUserRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotNull UserRole role,
        @Size(max = 20) String phone,
        @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = PasswordPolicy.CHARACTER_PATTERN, message = PasswordPolicy.CHARACTER_MESSAGE) String password) {
}
