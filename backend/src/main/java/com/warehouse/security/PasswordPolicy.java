package com.warehouse.security;

import com.warehouse.common.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;

public final class PasswordPolicy {
    public static final String CHARACTER_PATTERN = "(?s)(?=.*\\p{L})(?=.*[0-9]).*";
    public static final String CHARACTER_MESSAGE = "Mật khẩu phải có ít nhất một chữ và một số.";
    private PasswordPolicy() {}

    public static void validate(String password) {
        if (password == null || password.length() < 8 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR",
                    "Mật khẩu phải có ít nhất 8 ký tự và không vượt quá 72 byte UTF-8");
        }
        if (!password.matches(CHARACTER_PATTERN)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST,"VALIDATION_ERROR",CHARACTER_MESSAGE);
        }
    }
}
