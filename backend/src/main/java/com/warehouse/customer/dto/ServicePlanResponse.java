package com.warehouse.customer.dto;

import com.warehouse.common.enums.ServicePackage;
import java.math.BigDecimal;

public record ServicePlanResponse(ServicePackage code, BigDecimal capacityM3, int contractMonths,
        String description, Fee monthlyFee, Fee inboundFee, Fee outboundFee) {
    public record Fee(Long tariffId, String name, String unit, BigDecimal unitPrice) {}
}
