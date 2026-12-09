package com.warehouse.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import com.warehouse.security.PasswordPolicy;

public record ChangePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = PasswordPolicy.CHARACTER_PATTERN, message = PasswordPolicy.CHARACTER_MESSAGE) String newPassword) {
}
