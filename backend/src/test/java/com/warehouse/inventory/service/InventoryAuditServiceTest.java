package com.warehouse.inventory.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.inventory.dto.AuditStatusRequest;
import com.warehouse.inventory.dto.CountInventoryAuditItemRequest;
import com.warehouse.inventory.dto.CreateInventoryAuditRequest;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class InventoryAuditServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final InventoryMovementRecorder movements = mock(InventoryMovementRecorder.class);
    private final InventoryAuditService service = new InventoryAuditService(jdbc, movements);

    @Test
    void listValidatesPaginationAndMapsNullCountToEmptyPage() {
        assertThrows(BusinessException.class, () -> service.list(null, null, null, -1, 10));
        assertThrows(BusinessException.class, () -> service.list(null, null, null, 0, 0));
        assertThrows(BusinessException.class, () -> service.list(null, null, null, 0, 101));

        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(null);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        var result = service.list(null, null, null, 0, 10);

        assertEquals(0, result.totalElements());
        assertEquals(0, result.totalPages());
        assertEquals(0, result.content().size());
    }

    @Test
    void createValidatesZoneAndExplicitProductSelection() {
        assertThrows(
                BusinessException.class,
                () -> service.create(new CreateInventoryAuditRequest("Zone", "ZONE", null, null), 1L));
        assertThrows(
                BusinessException.class,
                () -> service.create(new CreateInventoryAuditRequest("Products", "PRODUCTS", null, List.of()), 1L));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void createSnapshotsWholeInventoryAndReturnsCreatedAudit() {
        List<Map<String, Object>> inventory = List.of(Map.of(
                "id", 31L, "product_id", 9L, "quantity", new BigDecimal("12")));
        List<Map<String, Object>> head = List.of(Map.of("id", 7L, "status", "DRAFT"));
        List<Map<String, Object>> details = List.of(Map.of("itemId", 1L, "systemQuantity", new BigDecimal("12")));
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(7L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(inventory, head, details);

        Map<String, Object> audit = service.create(
                new CreateInventoryAuditRequest("  Annual stocktake  ", "FULL", null, null), 4L);

        assertEquals("DRAFT", audit.get("status"));
        assertEquals(details, audit.get("items"));
        verify(jdbc).update(
                eq("INSERT INTO inventory_audit_items(audit_id,inventory_id,product_id,system_quantity) VALUES(?,?,?,?)"),
                eq(7L), eq(31L), eq(9L), eq(new BigDecimal("12")));
    }

    @Test
    void createUsesSelectedProductIdsAndAllowsZoneScopeWithZone() {
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(7L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(), List.of(Map.of("id", 7L)), List.of(),
                List.of(), List.of(Map.of("id", 7L)), List.of());

        service.create(new CreateInventoryAuditRequest("Zone", "ZONE", 2L, null), 4L);
        service.create(new CreateInventoryAuditRequest("Specific", "PRODUCTS", null, List.of(3L, 5L)), 4L);

        verify(jdbc).queryForList(
                eq("SELECT i.id,i.product_id,i.quantity FROM inventory i WHERE (? IS NULL OR i.zone_id=?) AND (?=0 OR i.product_id IN (?,?)) ORDER BY i.id"),
                any(Object[].class));
    }

    @Test
    void getRejectsMissingAuditAndReturnsItemsWithExistingAudit() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(), List.of(Map.of("id", 5L, "status", "COUNTING")), List.of(Map.of("itemId", 11L)));

        assertThrows(BusinessException.class, () -> service.get(5L));

        Map<String, Object> audit = service.get(5L);

        assertEquals("COUNTING", audit.get("status"));
        assertEquals(List.of(Map.of("itemId", 11L)), audit.get("items"));
    }

    @Test
    void startRequiresDraftAndAssignsAnAssignee() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(), List.of(Map.of("status", "COUNTING")));
        assertThrows(BusinessException.class, () -> service.start(3L, 8L));

        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 3L, "status", "DRAFT")),
                List.of(Map.of("id", 3L, "status", "COUNTING")),
                List.of());
        service.start(3L, 8L);

        verify(jdbc).update(
                eq("UPDATE inventory_audits SET status='COUNTING',assigned_to=?,started_at=? WHERE id=?"),
                eq(8L), any(), eq(3L));
    }

    @Test
    void countRequiresCountingStatus() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "DRAFT")));
        assertThrows(
                BusinessException.class,
                () -> service.count(2L, 1L, new CountInventoryAuditItemRequest(BigDecimal.ONE, null), 7L));
    }

    @Test
    void countReportsAnUnknownItem() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "COUNTING")));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(0);
        assertThrows(
                BusinessException.class,
                () -> service.count(2L, 1L, new CountInventoryAuditItemRequest(BigDecimal.ONE, null), 7L));
    }

    @Test
    void countUpdatesExistingItem() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "COUNTING")),
                List.of(Map.of("id", 2L, "status", "COUNTING")),
                List.of(),
                List.of());
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        service.count(2L, 1L, new CountInventoryAuditItemRequest(new BigDecimal("8"), " recount "), 7L);

        verify(jdbc).update(
                eq("UPDATE inventory_audit_items SET counted_quantity=?,variance=?-system_quantity,note=?,counted_by=?,counted_at=? WHERE id=? AND audit_id=?"),
                eq(new BigDecimal("8")), eq(new BigDecimal("8")), eq(" recount "), eq(7L), any(), eq(1L), eq(2L));
    }

    @Test
    void confirmRejectsAuditWithoutItems() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "COUNTING")), List.of());
        assertThrows(BusinessException.class, () -> service.confirm(2L, null, 7L));
    }

    @Test
    void confirmRejectsAuditWithUncountedItem() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "COUNTING")),
                java.util.Collections.singletonList(java.util.Collections.singletonMap("counted_quantity", null)));
        assertThrows(BusinessException.class, () -> service.confirm(2L, null, 7L));
    }

    @Test
    void confirmRejectsCountBelowAllocatedQuantity() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "COUNTING")),
                List.of(auditItem(new BigDecimal("2"), new BigDecimal("9"), new BigDecimal("3"))));

        BusinessException exception = assertThrows(
                BusinessException.class, () -> service.confirm(2L, new AuditStatusRequest(null, null), 7L));

        assertEquals("AUDIT_BELOW_ALLOCATED", exception.getCode());
        verify(jdbc, never()).update(eq("UPDATE inventory SET quantity=?,updated_at=? WHERE id=?"), any(Object[].class));
    }

    @Test
    void confirmAdjustsChangedQuantityAndSkipsMovementForUnchangedQuantity() {
        Map<String, Object> changed = auditItem(
                new BigDecimal("10"), new BigDecimal("7"), new BigDecimal("2"));
        Map<String, Object> unchanged = auditItem(
                new BigDecimal("5"), new BigDecimal("5"), new BigDecimal("2"));
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "COUNTING")),
                List.of(changed, unchanged),
                List.of(Map.of("id", 2L, "status", "CONFIRMED")),
                List.of());

        service.confirm(2L, new AuditStatusRequest(null, " confirmed "), 7L);

        verify(jdbc).update(
                eq("UPDATE inventory SET quantity=?,updated_at=? WHERE id=?"),
                eq(new BigDecimal("10")), any(), eq(31L));
        verify(movements).record(
                5L, 9L, 31L, "AUDIT_ADJUSTMENT", new BigDecimal("3"), new BigDecimal("7"),
                new BigDecimal("10"), "ZA-R1", "ZA-R1", "INVENTORY_AUDIT", 2L, 7L, " confirmed ");
    }

    @Test
    void cancelAllowsDraftOrCountingButRejectsFinalStates() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "CONFIRMED")));
        assertThrows(
                BusinessException.class,
                () -> service.cancel(2L, new AuditStatusRequest("reason", null), 7L));

        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 2L, "status", "DRAFT")),
                List.of(Map.of("id", 2L, "status", "CANCELLED")),
                List.of());
        service.cancel(2L, null, 7L);

        verify(jdbc).update(
                eq("UPDATE inventory_audits SET status='CANCELLED',cancel_reason=?,cancelled_by=? WHERE id=?"),
                eq(null), eq(7L), eq(2L));
    }

    private Map<String, Object> auditItem(BigDecimal counted, BigDecimal current, BigDecimal allocated) {
        return Map.of(
                "counted_quantity", counted,
                "current_quantity", current,
                "allocated_quantity", allocated,
                "customer_id", 5L,
                "product_id", 9L,
                "inventory_id", 31L,
                "location_code", "ZA-R1");
    }
}
