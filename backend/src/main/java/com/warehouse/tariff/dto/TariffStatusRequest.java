package com.warehouse.tariff.dto;

import jakarta.validation.constraints.Pattern;

public record TariffStatusRequest(@Pattern(regexp="ACTIVE|INACTIVE") String status) { }
