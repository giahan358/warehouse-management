package com.warehouse.customer.dto;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.validation.Validation;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;

class CreateMyCustomerProfileRequestTest {
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t"})
    void requiresTaxCodeWhenCreatingCustomerProfile(String taxCode) {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            var violations = factory.getValidator().validate(request(taxCode));
            assertThat(violations).anySatisfy(violation -> {
                assertThat(violation.getPropertyPath().toString()).isEqualTo("taxCode");
                assertThat(violation.getMessage()).isEqualTo("Vui lòng nhập mã số thuế.");
            });
        }
    }

    @Test
    void acceptsProfileWithTaxCode() {
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertThat(factory.getValidator().validate(request("0314892019"))).isEmpty();
        }
    }

    private CreateMyCustomerProfileRequest request(String taxCode) {
        return new CreateMyCustomerProfileRequest("Cửa hàng An Phát", "0900000000", "TP Hồ Chí Minh", taxCode,
                null, "customer@example.com", null, null, null);
    }
}
