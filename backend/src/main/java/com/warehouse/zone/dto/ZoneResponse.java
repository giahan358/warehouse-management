package com.warehouse.zone.dto;

import java.math.BigDecimal;
import java.util.List;

public record ZoneResponse(Long id, String zoneCode, String name, String status, BigDecimal capacityM3,
        BigDecimal usedM3, BigDecimal usedPercent, String storageCondition, List<String> allowedCategories) {}
