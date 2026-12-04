package com.warehouse.zone.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;

class WarehouseZoneCapacityServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final WarehouseZoneCapacityService service = new WarehouseZoneCapacityService(jdbc);

    @Test
    void binLocationDeterminesTheZoneInsteadOfTheProductsPreferredZone() {
        when(jdbc.queryForList(anyString(), eq("A"))).thenReturn(List.of(Map.of("id", 3L)));

        assertEquals(3L, service.resolveZoneId("za-R01-S01-B01", 9L));

        verify(jdbc).queryForList(anyString(), eq("A"));
    }

    @Test
    void unknownLocationZoneFallsBackToThePreferredZone() {
        when(jdbc.queryForList(anyString(), eq("A"))).thenReturn(List.of());

        assertEquals(9L, service.resolveZoneId("ZA-R01-S01-B01", 9L));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "Dock D-02"})
    void locationWithoutAZonePrefixUsesThePreferredZone(String location) {
        assertEquals(9L, service.resolveZoneId(location, 9L));
        verifyNoInteractions(jdbc);
    }

    @Test
    void activeLocationCanReceiveGoods() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("ZA-R01-S01-B01"))).thenReturn(1);

        assertDoesNotThrow(() -> service.ensureLocationActive("ZA-R01-S01-B01"));
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(ints = 0)
    void missingOrInactiveLocationCannotReceiveGoods(Integer activeCount) {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq("ZA-R01-S01-B01")))
                .thenReturn(activeCount);

        var error = assertThrows(BusinessException.class,
                () -> service.ensureLocationActive("ZA-R01-S01-B01"));

        assertEquals("WAREHOUSE_LOCATION_UNAVAILABLE", error.getCode());
    }

    @Test
    void capacityCheckIsUnnecessaryWithoutAnAdditionalPositiveVolumeOrZone() {
        service.ensureLocationActive(null);
        service.ensureCapacity(null, BigDecimal.ONE);
        service.ensureCapacity(3L, null);
        service.ensureCapacity(3L, BigDecimal.ZERO);
        service.ensureCapacity(3L, BigDecimal.ONE.negate());

        verifyNoInteractions(jdbc);
    }

    @Test
    void cannotAllocateCapacityInAMissingZone() {
        when(jdbc.queryForList(anyString(), eq(3L))).thenReturn(List.of());

        var error = assertThrows(BusinessException.class, () -> service.ensureCapacity(3L, BigDecimal.ONE));

        assertEquals("ZONE_NOT_FOUND", error.getCode());
    }

    @Test
    void cannotAllocateCapacityInAnInactiveZone() {
        when(jdbc.queryForList(anyString(), eq(3L))).thenReturn(
                List.of(Map.of("status", "INACTIVE", "capacity_m3", new BigDecimal("100"))));

        var error = assertThrows(BusinessException.class, () -> service.ensureCapacity(3L, BigDecimal.ONE));

        assertEquals("ZONE_INACTIVE", error.getCode());
        verify(jdbc, never()).queryForObject(anyString(), eq(BigDecimal.class), any(Object[].class));
    }

    @Test
    void acceptsCapacityAtTheExactLimitButRejectsAnyOverflow() {
        when(jdbc.queryForList(anyString(), eq(3L))).thenReturn(
                List.of(Map.of("status", "ACTIVE", "capacity_m3", new BigDecimal("100"))));
        when(jdbc.queryForObject(anyString(), eq(BigDecimal.class), eq(3L)))
                .thenReturn(new BigDecimal("90"));

        assertDoesNotThrow(() -> service.ensureCapacity(3L, new BigDecimal("10")));
        var error = assertThrows(BusinessException.class,
                () -> service.ensureCapacity(3L, new BigDecimal("10.001")));

        assertEquals("ZONE_CAPACITY_EXCEEDED", error.getCode());
    }
}
