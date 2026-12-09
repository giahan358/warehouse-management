package com.warehouse.zone.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.exception.BusinessException;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;

class WarehousePlacementTest {
    static final String BIN = "ZA-R01-S01-B01";
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final WarehouseZoneCapacityService service = new WarehouseZoneCapacityService(jdbc);

    void stock(String good, String allocated) {
        when(jdbc.queryForList(contains("FROM inventory WHERE"),eq(2L),eq(7L))).thenReturn(List.of(
                Map.of("location_code",BIN,"quantity",new BigDecimal(good),"allocated_quantity",new BigDecimal(allocated))));
    }

    @ParameterizedTest @CsvSource({"1,0", "0,1", "10,3"})
    void stockedOrReservedSkuKeepsItsExistingBin(String good, String allocated) {
        stock(good,allocated);
        var state = service.placementState(2L,7L,9L);
        assertTrue(state.locked()); assertEquals(BIN,state.locationCode());
        verify(jdbc,never()).queryForList(contains("inbound_receipt_items"),any(Object[].class));
    }

    @Test void depletedSkuWithNoOutstandingOrdersCanChooseANewLocation() {
        stock("0","0");
        var state = service.placementState(2L,7L,9L);
        assertFalse(state.locked()); assertNull(state.locationCode());
    }

    @Test void earlierInboundReservationTakesPrecedenceAndSkipsBlankLocations() {
        stock("0","0");
        Map<String,Object> missing = new HashMap<>(); missing.put("location_code",null);
        when(jdbc.queryForList(contains("inbound_receipt_items"),eq(2L),eq(7L),eq(9L))).thenReturn(
                List.of(missing,Map.of("location_code"," "),Map.of("location_code","ZA-R02-S01-B01")));
        var state = service.placementState(2L,7L,9L);
        assertTrue(state.locked()); assertEquals("ZA-R02-S01-B01",state.locationCode());
        verify(jdbc).queryForList(contains("r.id<?"),eq(2L),eq(7L),eq(9L));
    }

    @Test void incompleteEarlierReservationKeepsTheOldBinUntilThatReceiptIsResolved() {
        stock("0","0");
        when(jdbc.queryForList(contains("inbound_receipt_items"),eq(2L),eq(7L),eq(9L)))
                .thenReturn(List.of(Map.of("location_code","")));
        var state = service.placementState(2L,7L,9L);
        assertTrue(state.locked()); assertEquals(BIN,state.locationCode());
    }

    @ParameterizedTest @NullSource @ValueSource(ints={0,1})
    void newSkuCanBePlacedOnlyWhenNoOutboundOperationRemains(Integer pending) {
        when(jdbc.queryForObject(contains("outbound_order_items"),eq(Integer.class),eq(2L),eq(7L))).thenReturn(pending);
        var state = service.placementState(2L,7L,9L);
        assertEquals(pending != null && pending > 0,state.locked());
        assertNull(state.locationCode());
    }

    @ParameterizedTest @ValueSource(longs={1,2})
    void placementMustBeInsideTheProductsPreferredZone(long preferred) {
        when(jdbc.queryForObject(contains("COUNT(*)"),eq(Integer.class),eq(BIN))).thenReturn(1);
        when(jdbc.queryForList(contains("SELECT zone_id"),eq(BIN))).thenReturn(List.of(Map.of("zone_id",1L)));
        if (preferred==1) assertEquals(1L,service.validatePlacement(BIN,preferred));
        else assertEquals("PRODUCT_LOCATION_ZONE_MISMATCH",assertThrows(BusinessException.class,
                ()->service.validatePlacement(BIN,preferred)).getCode());
    }

    @Test void unrestrictedProductCanUseAnyActiveZoneButMissingBinIsRejected() {
        when(jdbc.queryForObject(contains("COUNT(*)"),eq(Integer.class),eq(BIN))).thenReturn(1);
        when(jdbc.queryForList(contains("SELECT zone_id"),eq(BIN))).thenReturn(List.of(Map.of("zone_id",3L)));
        assertEquals(3L,service.validatePlacement(BIN,null));
        assertEquals("RECEIPT_LOCATION_REQUIRED",assertThrows(BusinessException.class,
                ()->service.validatePlacement(null,null)).getCode());
        assertEquals("WAREHOUSE_LOCATION_UNAVAILABLE",assertThrows(BusinessException.class,
                ()->service.validatePlacement("MISSING",null)).getCode());
    }

    @Test void optionsAreScopedToThePreferredZoneAndExposeItsRemainingVolume() {
        var options = List.<Map<String,Object>>of(Map.of("locationCode",BIN,"zoneId",1L,"availableVolumeM3",new BigDecimal("35")));
        when(jdbc.queryForList(contains("GREATEST"),eq(1L),eq(1L))).thenReturn(options);
        assertSame(options,service.placementOptions(1L));
        verify(jdbc).queryForList(contains("l.status='ACTIVE' AND z.status='ACTIVE'"),eq(1L),eq(1L));
        assertTrue(service.placementOptions(null).isEmpty());
    }

    @Test void batchCapacityIncludesEarlierItemsAssignedToTheSameZone() {
        when(jdbc.queryForList(contains("SELECT status,capacity_m3"),eq(1L))).thenReturn(List.of(
                Map.of("status","ACTIVE","capacity_m3",new BigDecimal("100"))));
        when(jdbc.queryForObject(contains("SUM(i.quantity"),eq(BigDecimal.class),eq(1L))).thenReturn(new BigDecimal("80"));
        assertDoesNotThrow(()->service.ensureCapacity(1L,new BigDecimal("10"),new BigDecimal("10")));
        assertEquals("ZONE_CAPACITY_EXCEEDED",assertThrows(BusinessException.class,
                ()->service.ensureCapacity(1L,new BigDecimal("11"),new BigDecimal("10"))).getCode());
        assertDoesNotThrow(()->service.ensureCapacity(1L,BigDecimal.ONE,null));
    }

    void automaticZone() {
        when(jdbc.queryForList(contains("SELECT z.id, z.zone_code"))).thenReturn(List.of(Map.of("id",1L,"zone_code","A")));
        when(jdbc.queryForList(contains("SELECT z.id, z.zone_code"),eq(1L))).thenReturn(List.of(Map.of("id",1L,"zone_code","A")));
        when(jdbc.queryForList(contains("SELECT status,capacity_m3"),eq(1L))).thenReturn(List.of(Map.of("status","ACTIVE","capacity_m3",new BigDecimal("100"))));
        when(jdbc.queryForObject(contains("SUM(i.quantity"),eq(BigDecimal.class),eq(1L))).thenReturn(new BigDecimal("80"));
    }

    @ParameterizedTest @ValueSource(booleans={true,false})
    void legacyAutomaticPlacementBalancesExistingAndPlannedItems(boolean enforce) {
        automaticZone();
        when(jdbc.queryForList(contains("AS occupiedItems"),eq(1L))).thenReturn(List.of(
                Map.of("locationCode",BIN,"occupiedItems",0),Map.of("locationCode","ZA-R02-S01-B01","occupiedItems",1)));
        var assignment = service.assignAutomaticLocation(enforce ? 1L : null,new BigDecimal("10"),Map.of(),Map.of(BIN,5),enforce);
        assertEquals("ZA-R02-S01-B01",assignment.locationCode()); assertEquals(1L,assignment.zoneId());
    }

    @Test void legacyAutomaticPlacementRejectsInactiveZonesFullZonesAndMissingBins() {
        assertEquals("WAREHOUSE_LOCATION_UNAVAILABLE",assertThrows(BusinessException.class,
                ()->service.assignAutomaticLocation(null,BigDecimal.ONE,Map.of(),Map.of(),true)).getCode());
        automaticZone();
        assertEquals("ZONE_CAPACITY_EXCEEDED",assertThrows(BusinessException.class,
                ()->service.assignAutomaticLocation(1L,new BigDecimal("30"),Map.of(),Map.of(),true)).getCode());
        assertEquals("ZONE_CAPACITY_EXCEEDED",assertThrows(BusinessException.class,
                ()->service.assignAutomaticLocation(1L,null,Map.of(),Map.of(),false)).getCode());
    }

    @ParameterizedTest @ValueSource(strings={"INACTIVE","MISSING"})
    void capacityIsRecheckedAfterSelectingACandidateZone(String status) {
        automaticZone();
        when(jdbc.queryForList(contains("SELECT status,capacity_m3"),eq(1L))).thenReturn(status.equals("MISSING")
                ? List.of() : List.of(Map.of("status",status,"capacity_m3",new BigDecimal("100"))));
        assertEquals("ZONE_CAPACITY_EXCEEDED",assertThrows(BusinessException.class,
                ()->service.assignAutomaticLocation(1L,BigDecimal.ONE,Map.of(),Map.of(),true)).getCode());
    }

    @Test void anUnusedZoneWithNoExistingVolumeCanReceiveAnItemAtItsLimit() {
        automaticZone();
        when(jdbc.queryForObject(contains("SUM(i.quantity"),eq(BigDecimal.class),eq(1L))).thenReturn(null);
        when(jdbc.queryForList(contains("AS occupiedItems"),eq(1L))).thenReturn(List.of(Map.of("locationCode",BIN,"occupiedItems",0)));
        assertEquals(BIN,service.assignAutomaticLocation(1L,new BigDecimal("100"),Map.of(),Map.of(),true).locationCode());
    }
}
