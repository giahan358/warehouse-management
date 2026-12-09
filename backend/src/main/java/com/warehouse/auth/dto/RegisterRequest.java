package com.warehouse.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import com.warehouse.security.PasswordPolicy;

public record RegisterRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 8, max = 72) @Pattern(regexp = PasswordPolicy.CHARACTER_PATTERN, message = PasswordPolicy.CHARACTER_MESSAGE) String password,
        @Size(max = 20) String phone) {
}
