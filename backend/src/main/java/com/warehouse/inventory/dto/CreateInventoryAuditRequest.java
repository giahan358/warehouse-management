package com.warehouse.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record CreateInventoryAuditRequest(
        @NotBlank @Size(max=150) String name,
        @NotBlank @Pattern(regexp="FULL|ZONE|PRODUCTS") String scope,
        Long zoneId,
        List<Long> productIds) {}
