package com.warehouse.zone.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.zone.dto.ZoneRequest;
import com.warehouse.zone.dto.ZoneStatusRequest;
import com.warehouse.zone.dto.ZoneUpdateRequest;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

class WarehouseZoneServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final WarehouseZoneService service = new WarehouseZoneService(jdbc);
    private final Map<String, Object> row = new HashMap<>(Map.of(
            "id", 3L, "zone_code", "A", "name", "Khu thường", "status", "ACTIVE",
            "capacity_m3", new BigDecimal("50"), "used_m3", new BigDecimal("12.5"), "storage_condition", "Dry"));

    @BeforeEach
    void databaseRows() throws Exception {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(row));
        ResultSet rs = mock(ResultSet.class);
        when(rs.getString(1)).thenReturn("PHARMA");
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<String>>any(), any(Object[].class)))
                .thenAnswer(invocation -> {
                    RowMapper<String> mapper = invocation.getArgument(1);
                    return List.of(mapper.mapRow(rs, 0));
                });
        when(jdbc.queryForObject(contains("WHERE zone_code"), eq(Long.class), eq("A"))).thenReturn(3L);
    }

    @Test
    void mapsCapacityUsageAndCategoryForSearchAndDetail() {
        var zone = service.list(true, " KHU ").getFirst();
        assertEquals(3L, zone.id());
        assertEquals("A", zone.zoneCode());
        assertEquals("Khu thường", zone.name());
        assertEquals("ACTIVE", zone.status());
        assertEquals(new BigDecimal("50"), zone.capacityM3());
        assertEquals(new BigDecimal("12.5"), zone.usedM3());
        assertEquals(new BigDecimal("25.00"), zone.usedPercent());
        assertEquals("Dry", zone.storageCondition());
        assertEquals(List.of("PHARMA"), zone.allowedCategories());
        verify(jdbc).queryForList(contains("ORDER BY z.zone_code"), eq(true), eq("khu"), eq("khu"), eq("khu"));
        assertEquals(zone, service.get(3L));
    }

    @Test
    void optionalFiltersAndZeroCapacityRemainReadable() {
        row.put("capacity_m3", BigDecimal.ZERO);
        row.put("used_m3", BigDecimal.ZERO);
        assertEquals(BigDecimal.ZERO, service.list(null, null).getFirst().usedPercent());
        assertEquals(1, service.list(false, "").size());
        verify(jdbc).queryForList(contains("ORDER BY z.zone_code"), eq(false), isNull(), isNull(), isNull());
    }

    @Test
    void createsActiveZoneWithNormalizedCodeConditionAndCategories() {
        var result = service.create(new ZoneRequest(" a ", " Khu thường ", new BigDecimal("50"),
                " Dry ", Arrays.asList(null, " ", " pharma ")), "admin@example.com");
        assertEquals(3L, result.id());
        verify(jdbc).update(startsWith("INSERT INTO warehouse_zones("), eq("A"), eq("Khu thường"),
                eq(new BigDecimal("50")), eq("Dry"), eq("admin@example.com"), eq("admin@example.com"));
        verify(jdbc).update(startsWith("DELETE FROM warehouse_zone_categories"), eq(3L));
        verify(jdbc, times(1)).update(startsWith("INSERT INTO warehouse_zone_categories"), eq(3L), eq("PHARMA"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void optionalConditionAndCategoriesCanBeOmitted(String condition) {
        service.create(new ZoneRequest("A", "Khu thường", new BigDecimal("50"), condition, null), "admin@example.com");
        verify(jdbc).update(startsWith("INSERT INTO warehouse_zones("), eq("A"), eq("Khu thường"),
                eq(new BigDecimal("50")), isNull(), eq("admin@example.com"), eq("admin@example.com"));
        verify(jdbc, never()).update(startsWith("INSERT INTO warehouse_zone_categories"), any(Object[].class));
    }

    @Test
    void duplicateZoneCodeIsReportedWithoutChangingCategories() {
        when(jdbc.update(startsWith("INSERT INTO warehouse_zones("), any(Object[].class)))
                .thenThrow(new DuplicateKeyException("duplicate"));
        assertEquals("ZONE_CODE_EXISTS", assertThrows(BusinessException.class,
                () -> service.create(new ZoneRequest("A", "Khu thường", BigDecimal.TEN, null, List.of()), "admin@example.com")).getCode());
        verify(jdbc, never()).update(startsWith("DELETE FROM warehouse_zone_categories"), any(Object[].class));
    }

    @Test
    void cannotReduceCapacityBelowOccupiedVolume() {
        assertEquals("ZONE_CAPACITY_BELOW_USAGE", assertThrows(BusinessException.class,
                () -> service.update(3L, new ZoneUpdateRequest("Khu thường", BigDecimal.TEN, null, List.of()), "admin@example.com")).getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void capacityEqualToUsageIsAllowedAndCategoriesCanBeCleared() {
        service.update(3L, new ZoneUpdateRequest(" Khu A ", new BigDecimal("12.5"), " ", List.of()), "admin@example.com");
        verify(jdbc).update(startsWith("UPDATE warehouse_zones SET name"), eq("Khu A"),
                eq(new BigDecimal("12.5")), isNull(), eq("admin@example.com"), eq(3L));
        verify(jdbc).update(startsWith("DELETE FROM warehouse_zone_categories"), eq(3L));
        verify(jdbc, never()).update(startsWith("INSERT INTO warehouse_zone_categories"), any(Object[].class));
    }

    @Test
    void zoneContainingStockCannotBeDisabledButCanBeActivated() {
        assertEquals("ZONE_HAS_STOCK", assertThrows(BusinessException.class,
                () -> service.setStatus(3L, new ZoneStatusRequest("INACTIVE"))).getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        service.setStatus(3L, new ZoneStatusRequest("ACTIVE"));
        verify(jdbc).update(startsWith("UPDATE warehouse_zones SET status"), eq("ACTIVE"), eq(3L));
    }

    @Test
    void emptyZoneCanBeDisabled() {
        row.put("used_m3", BigDecimal.ZERO);
        service.setStatus(3L, new ZoneStatusRequest("INACTIVE"));
        verify(jdbc).update(startsWith("UPDATE warehouse_zones SET status"), eq("INACTIVE"), eq(3L));
    }

    @Test
    void missingZoneCannotBeReadEditedOrDisabled() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());
        assertEquals("ZONE_NOT_FOUND", assertThrows(BusinessException.class, () -> service.get(99L)).getCode());
        assertEquals("ZONE_NOT_FOUND", assertThrows(BusinessException.class,
                () -> service.update(99L, new ZoneUpdateRequest("Khu", BigDecimal.TEN, null, null), "admin@example.com")).getCode());
        assertEquals("ZONE_NOT_FOUND", assertThrows(BusinessException.class,
                () -> service.setStatus(99L, new ZoneStatusRequest("INACTIVE"))).getCode());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }
}
