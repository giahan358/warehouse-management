package com.warehouse.vehicle.dto;

import java.math.BigDecimal;

public record VehicleResponse(Long id, String plateNumber, String vehicleType, String carrierName,
        BigDecimal capacityTons, String status) {}
