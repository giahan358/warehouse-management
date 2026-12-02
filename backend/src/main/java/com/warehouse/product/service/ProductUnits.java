package com.warehouse.product.service;

import com.warehouse.common.exception.BusinessException;
import java.util.List;
import java.util.Locale;
import org.springframework.http.HttpStatus;

/** Physical stock units, separate from invoice service units such as m3/trip/period. */
public final class ProductUnits {
    public static final List<String> VALUES = List.of("cái", "chiếc", "chai", "hộp", "thùng", "gói", "kiện", "bộ", "pallet");
    private ProductUnits() {}

    public static void validate(String unit) {
        if (unit == null || !VALUES.contains(unit.trim().toLowerCase(Locale.ROOT))) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PRODUCT_UNIT",
                    "Vui lòng chọn đơn vị hàng hóa hợp lệ. m³, chuyến và kỳ là đơn vị tính phí dịch vụ.");
        }
    }
}
