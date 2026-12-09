package com.warehouse.zone.service;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.zone.dto.*;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
class WarehouseZoneServiceTest {
 private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
 private final WarehouseZoneService service=new WarehouseZoneService(jdbc);
 private Map<String,Object> row() {
  return new HashMap<>(Map.of("id",1L,"zone_code","A","name","Khu thường","status","ACTIVE","capacity_m3",new BigDecimal("2000"),"used_m3",new BigDecimal("125"),"storage_condition","Dry"));
 }
 @Test void readsFixedZoneAndItsUsagePercentage() {
  when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(row()));
  var zone=service.get(1L);
  assertEquals(new BigDecimal("2000"),zone.capacityM3()); assertEquals(new BigDecimal("6.25"),zone.usedPercent());
  assertEquals(1,service.list(true,null).size());
 }
 @Test void refusesAdditionalZonesWithoutWritingAnything() {
  var ex=assertThrows(BusinessException.class,()->service.create(new ZoneRequest("D","Extra",new BigDecimal("2000"),null,List.of()),"admin@example.com"));
  assertEquals("FIXED_WAREHOUSE_ZONES",ex.getCode()); verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
 @Test void refusesChangingFixedCapacity() {
  when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(row()));
  assertEquals("ZONE_CAPACITY_FIXED",assertThrows(BusinessException.class,()->service.update(1L,new ZoneUpdateRequest("Khu A",new BigDecimal("3000"),null,List.of()),"admin@example.com")).getCode());
  verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
 @Test void stillAllowsMetadataChangesAndCategoryClearing() {
  when(jdbc.queryForList(anyString(),any(Object[].class))).thenReturn(List.of(row()));
  service.update(1L,new ZoneUpdateRequest(" Khu A ",new BigDecimal("2000")," ",List.of()),"admin@example.com");
  verify(jdbc).update(startsWith("UPDATE warehouse_zones SET name"),eq("Khu A"),eq(new BigDecimal("2000")),isNull(),eq("admin@example.com"),eq(1L));
  verify(jdbc).update(startsWith("DELETE FROM warehouse_zone_categories"),eq(1L));
 }
 @Test void cannotDisableAFixedZone() {
  assertEquals("FIXED_WAREHOUSE_ZONES",assertThrows(BusinessException.class,()->service.setStatus(1L,new ZoneStatusRequest("INACTIVE"))).getCode());
  verify(jdbc,never()).update(anyString(),any(Object[].class));
 }
 @Test void refusesUnknownZoneWhenReadingOrEditing() {
  assertEquals("ZONE_NOT_FOUND",assertThrows(BusinessException.class,()->service.get(99L)).getCode());
  assertEquals("ZONE_NOT_FOUND",assertThrows(BusinessException.class,()->service.update(99L,new ZoneUpdateRequest("Missing",new BigDecimal("2000"),null,List.of()),"admin@example.com")).getCode());
 }
}
