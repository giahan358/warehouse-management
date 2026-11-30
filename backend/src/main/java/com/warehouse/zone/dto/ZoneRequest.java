package com.warehouse.zone.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Pattern;
import java.math.BigDecimal;
import java.util.List;

public record ZoneRequest(
        @NotBlank @Pattern(regexp = "[A-Z]", message = "Mã zone hiện hỗ trợ một ký tự A-Z để khớp mã vị trí ZA-R01-S01-B01") String zoneCode,
        @NotBlank @Size(max = 120) String name,
        @NotNull @DecimalMin("0.0") BigDecimal capacityM3,
        @Size(max = 100) String storageCondition,
        List<@Size(max = 30) String> allowedCategories) {}
