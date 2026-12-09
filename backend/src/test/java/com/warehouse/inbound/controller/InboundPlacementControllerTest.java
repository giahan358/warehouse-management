package com.warehouse.inbound.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.zone.service.WarehouseZoneCapacityService;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class InboundPlacementControllerTest {
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final WarehouseZoneCapacityService zones = mock(WarehouseZoneCapacityService.class);
    final InboundPlacementController controller = new InboundPlacementController(jdbc,zones);

    @Test void missingReceiptDoesNotExposePlacementOptions() {
        assertEquals("RECEIPT_NOT_FOUND",assertThrows(BusinessException.class,()->controller.options(9L)).getCode());
        verifyNoInteractions(zones);
    }

    @Test void returnsLockedStockLocationAndChoicesForANewSkuWithoutAPreferredZone() {
        when(jdbc.queryForList(contains("SELECT customer_id"),eq(9L))).thenReturn(List.of(Map.of("customer_id",2L)));
        Map<String,Object> fresh = new HashMap<>();
        fresh.put("id",12L); fresh.put("product_id",8L); fresh.put("preferred_zone_id",null); fresh.put("volume_m3",new BigDecimal("0.05"));
        when(jdbc.queryForList(contains("JOIN products"),eq(9L))).thenReturn(List.of(
                Map.of("id",11L,"product_id",7L,"preferred_zone_id",1L,"volume_m3",new BigDecimal("0.01")),fresh));
        when(zones.placementState(2L,7L,9L)).thenReturn(new WarehouseZoneCapacityService.PlacementState(true,"ZA-BIN","Vị trí cố định"));
        when(zones.placementState(2L,8L,9L)).thenReturn(new WarehouseZoneCapacityService.PlacementState(false,null,"Chọn vị trí"));
        when(zones.resolveZoneId("ZA-BIN",1L)).thenReturn(1L);
        var choices = List.<Map<String,Object>>of(Map.of("locationCode","ZB-BIN","zoneId",2L));
        when(zones.placementOptions(null)).thenReturn(choices);

        var response = controller.options(9L);
        assertTrue(response.success()); assertEquals(2,response.data().size());
        var locked = response.data().get(0); var selectable = response.data().get(1);
        assertEquals(11L,locked.get("itemId")); assertEquals(true,locked.get("locked"));
        assertEquals("ZA-BIN",locked.get("locationCode")); assertEquals(1L,locked.get("zoneId"));
        assertEquals(List.of(),locked.get("options"));
        assertEquals(false,selectable.get("locked")); assertNull(selectable.get("locationCode"));
        assertNull(selectable.get("zoneId")); assertEquals(choices,selectable.get("options"));
        verify(zones,never()).placementOptions(1L);
    }

    @Test void existingReceiptWithoutItemsReturnsAnEmptyList() {
        when(jdbc.queryForList(contains("SELECT customer_id"),eq(9L))).thenReturn(List.of(Map.of("customer_id",2L)));
        assertEquals(List.of(),controller.options(9L).data());
    }
}
