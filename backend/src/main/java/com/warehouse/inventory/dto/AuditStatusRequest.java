package com.warehouse.inventory.dto;

import jakarta.validation.constraints.Size;

public record AuditStatusRequest(@Size(max=1000) String reason, @Size(max=1000) String note) {}
