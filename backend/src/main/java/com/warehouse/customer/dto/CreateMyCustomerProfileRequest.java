package com.warehouse.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import com.warehouse.common.enums.ServicePackage;

public record CreateMyCustomerProfileRequest(
        @NotBlank @Size(max = 200) String businessName,
        @NotBlank @Size(max = 20) String phone,
        @NotBlank @Size(max = 500) String address,
        @NotBlank(message = "Vui lòng nhập mã số thuế.") @Size(max = 20) String taxCode,
        @Size(max = 150) String legalRepresentative,
        @Email @Size(max = 255) String billingEmail,
        @Size(max = 100) String bankName,
        @Size(max = 30) String bankAccountNumber,
        @Size(max = 150) String bankAccountHolder,
        ServicePackage servicePackage) {

    public CreateMyCustomerProfileRequest(String businessName, String phone, String address, String taxCode,
            String legalRepresentative, String billingEmail, String bankName, String bankAccountNumber,
            String bankAccountHolder) {
        this(businessName, phone, address, taxCode, legalRepresentative, billingEmail, bankName,
                bankAccountNumber, bankAccountHolder, ServicePackage.STANDARD);
    }
}
