package com.warehouse.vehicle.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record VehicleRequest(
        @NotBlank @Size(max = 20) String plateNumber,
        @NotBlank @Size(max = 40) String vehicleType,
        @NotBlank @Size(max = 120) String carrierName,
        @DecimalMin("0.0") BigDecimal capacityTons) {}
