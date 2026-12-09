package com.warehouse.product.service;

import com.warehouse.common.exception.BusinessException;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/** Physical stock units, separate from invoice service units such as m3/trip/period. */
public final class ProductUnits {
    public static final List<String> VALUES = List.of("cái", "chai", "hộp", "thùng", "gói");
    private ProductUnits() {}

    public static void validate(String unit) {
        if (unit == null || !VALUES.contains(unit.trim().toLowerCase(Locale.ROOT))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PRODUCT_UNIT",
                    "Vui lòng chọn một trong các đơn vị: cái, chai, hộp, thùng, gói.");
        }
    }
}
