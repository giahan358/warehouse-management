package com.warehouse.inventory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Positive;

public record UpdateInventoryLocationRequest(@NotBlank @Size(max = 50) String locationCode, @Positive Long zoneId, @Size(max=1000) String reason) {
    public UpdateInventoryLocationRequest(String locationCode) { this(locationCode, null, null); }
}
