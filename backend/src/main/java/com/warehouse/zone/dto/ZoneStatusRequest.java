package com.warehouse.zone.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

public record ZoneStatusRequest(@NotBlank @Pattern(regexp = "ACTIVE|INACTIVE") String status) {}
