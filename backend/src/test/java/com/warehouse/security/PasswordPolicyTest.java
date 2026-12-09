package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.*;
import com.warehouse.auth.dto.ChangePasswordRequest;
import com.warehouse.auth.dto.RegisterRequest;
import com.warehouse.auth.dto.SetupPasswordRequest;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.user.dto.CreateUserRequest;
import jakarta.validation.Validation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class PasswordPolicyTest {
    @ParameterizedTest
    @ValueSource(strings={"password123","Abc123!@","Mậtkhẩu123","1234567a"})
    void allowsLettersAndNumbersWithOptionalSpecialCharacters(String password) {
        assertDoesNotThrow(() -> PasswordPolicy.validate(password));
    }

    @ParameterizedTest
    @ValueSource(strings={"abcdefgh","12345678","!!!!!!!!","abc!@#$%","123!@#$%","Abc123!"})
    void rejectsMissingLettersNumbersOrMinimumLength(String password) {
        assertEquals("VALIDATION_ERROR",assertThrows(BusinessException.class,() -> PasswordPolicy.validate(password)).getCode());
    }

    @Test void preservesBcryptByteLimitAndRejectsNull() {
        assertDoesNotThrow(() -> PasswordPolicy.validate("é".repeat(35)+"a1"));
        assertThrows(BusinessException.class,() -> PasswordPolicy.validate("é".repeat(36)+"a1"));
        assertThrows(BusinessException.class,() -> PasswordPolicy.validate(null));
    }

    @Test void allPasswordCreationDtosEnforceTheSameRuleWithoutConstrainingCurrentPassword() {
        try (var factory=Validation.buildDefaultValidatorFactory()) {
            var validator=factory.getValidator();
            for (String password : new String[]{"abcdefgh","12345678","!!!!!!!!"}) {
                Object[] requests={
                    new RegisterRequest("User","user@example.com",password,null),
                    new SetupPasswordRequest("token",password),
                    new ChangePasswordRequest("old-password",password),
                    new CreateUserRequest("Staff","staff@example.com",UserRole.WAREHOUSE_STAFF,null,password)
                };
                for (Object request:requests) assertTrue(validator.validate(request).stream()
                        .anyMatch(v -> PasswordPolicy.CHARACTER_MESSAGE.equals(v.getMessage())));
            }
            assertTrue(validator.validate(new ChangePasswordRequest("old-password","Abc123!@")).isEmpty());
        }
    }
}
