package com.warehouse.common.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

class EnumParserTest {
    @Test
    void treatsNullAndBlankFiltersAsAbsent() {
        assertNull(EnumParser.parseFilter(null, UserRole.class, "role"));
        assertNull(EnumParser.parseFilter("  ", UserRole.class, "role"));
    }

    @Test
    void normalizesFilterBeforeParsing() {
        assertEquals("WAREHOUSE_STAFF", EnumParser.parseFilter(
                " warehouse_staff ", UserRole.class, "role"));
    }

    @Test
    void rejectsUnknownEnumValueWithFieldSpecificError() {
        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> EnumParser.parseFilter("root", UserRole.class, "role"));

        assertEquals("INVALID_REQUEST", exception.getCode());
        assertEquals("Bộ lọc role không hợp lệ", exception.getMessage());
    }
}
