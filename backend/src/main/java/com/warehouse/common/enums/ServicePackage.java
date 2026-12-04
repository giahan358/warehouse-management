package com.warehouse.common.enums;

public enum ServicePackage {
    STANDARD,
    PRO,
    ENTERPRISE;

    public java.math.BigDecimal defaultCapacityM3() {
        return java.math.BigDecimal.valueOf(switch (this) {
            case STANDARD -> 100;
            case PRO -> 500;
            case ENTERPRISE -> 1500;
        });
    }
}
