package com.warehouse.customer.dto;

import com.warehouse.common.enums.ServicePackage;
import jakarta.validation.constraints.NotNull;

public record RequestServicePlanChangeRequest(@NotNull ServicePackage servicePackage) {
}
