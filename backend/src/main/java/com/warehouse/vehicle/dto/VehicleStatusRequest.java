package com.warehouse.vehicle.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record VehicleStatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|INACTIVE") String status) {}
