package com.warehouse.tariff.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;

public record TariffRequest(@NotBlank @Size(max=50) String code, @NotBlank @Size(max=150) String name,
        @NotBlank @Size(max=40) String serviceType, @Size(max=20) String servicePackage,
        @NotBlank @Size(max=30) String unit, @NotNull @DecimalMin("0.00") BigDecimal unitPrice,
        @NotNull LocalDate effectiveFrom, LocalDate effectiveTo) { }
