package com.warehouse.customer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import java.sql.Date;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class CustomerWorkflowServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final CustomerWorkflowService service = new CustomerWorkflowService(jdbc);

    @Test
    void contractsAndContactsRequireExistingCustomer() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(0);

        assertThrows(BusinessException.class, () -> service.contracts(3L, null));
        assertThrows(BusinessException.class, () -> service.contacts(3L));
        assertThrows(BusinessException.class, () -> service.createContract(3L, Map.of(), "owner@example.com"));
        verify(jdbc, never()).queryForList(anyString(), any(Object[].class));
    }

    @Test
    void contractLookupReturnsMatchAndReportsMissingContract() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(), List.of(Map.of("id", 4L, "status", "ACTIVE")));

        assertThrows(BusinessException.class, () -> service.contract(3L, 4L));
        assertEquals("ACTIVE", service.contract(3L, 4L).get("status"));
    }

    @Test
    void createContractRequiresCapacityAndValidDateRange() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);

        assertThrows(BusinessException.class, () -> service.createContract(3L, Map.of(), "owner@example.com"));
        assertThrows(
                BusinessException.class,
                () -> service.createContract(
                        3L,
                        Map.of("capacityM3", 100, "startDate", "2026-02-01", "endDate", "2026-01-31"),
                        "owner@example.com"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void createContractPersistsDefaultsAndReturnsThePersistedContract() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForObject(
                        eq("SELECT id FROM customer_contracts WHERE contract_code=?"),
                        eq(Long.class),
                        any(Object[].class)))
                .thenReturn(9L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("id", 9L, "status", "ACTIVE")));

        Map<String, Object> result = service.createContract(
                3L,
                Map.of("capacityM3", 120, "servicePackage", "STANDARD", "note", "renewal"),
                "owner@example.com");

        assertEquals(9L, result.get("id"));
        verify(jdbc).update(
                eq("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?"),
                eq("STANDARD"), eq(120), eq(3L));
    }

    @Test
    void renewUsesDefaultsAndPreviousContractValues() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForObject(
                        eq("SELECT id FROM customer_contracts WHERE contract_code=?"),
                        eq(Long.class),
                        any(Object[].class)))
                .thenReturn(10L);
        Map<String, Object> oldContract = Map.of(
                "id", 8L,
                "end_date", Date.valueOf(LocalDate.now().minusDays(1)),
                "service_package", "PREMIUM",
                "capacity_m3", 500,
                "tariff_id", 6L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(oldContract), List.of(Map.of("id", 10L, "status", "ACTIVE")));

        Map<String, Object> renewed = service.renew(3L, 8L, Map.of(), "owner@example.com");

        assertEquals(10L, renewed.get("id"));
        verify(jdbc).update(eq("UPDATE customer_contracts SET status='RENEWED' WHERE id=?"), eq(8L));
        verify(jdbc).update(
                eq("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?"),
                eq("PREMIUM"), eq(500), eq(3L));
    }

    @Test
    void renewAcceptsStringDateAndExplicitTermLength() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForObject(
                        eq("SELECT id FROM customer_contracts WHERE contract_code=?"),
                        eq(Long.class),
                        any(Object[].class)))
                .thenReturn(10L);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of(
                        "id", 8L,
                        "end_date", "2025-01-31",
                        "service_package", "STANDARD",
                        "capacity_m3", 100)),
                List.of(Map.of("id", 10L, "status", "ACTIVE")));

        service.renew(3L, 8L, Map.of("startDate", "2025-02-01", "months", 6), "owner@example.com");

        verify(jdbc).update(
                eq("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?"),
                eq("STANDARD"), eq(100), eq(3L));
    }

    @Test
    void contactOperationsReturnRowsAndValidateStatus() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(Map.of("id", 5L, "status", "ACTIVE")));

        assertEquals("ACTIVE", service.createContact(
                3L,
                Map.of("fullName", "A", "phone", "1", "permissionType", "READ"),
                "owner@example.com").get("status"));
        assertEquals(1, service.contacts(3L).size());
        assertThrows(BusinessException.class, () -> service.contactStatus(3L, 5L, "SUSPENDED"));
        assertEquals("ACTIVE", service.updateContact(3L, 5L, Map.of("fullName", "B")).get("status"));
        assertEquals("ACTIVE", service.contactStatus(3L, 5L, "ACTIVE").get("status"));

        verify(jdbc).update(
                eq("UPDATE customer_authorized_contacts SET status=? WHERE customer_id=? AND id=?"),
                eq("ACTIVE"), eq(3L), eq(5L));
    }

    @Test
    void contactUpdateAndStatusRejectUnknownContact() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        assertThrows(BusinessException.class, () -> service.updateContact(3L, 5L, Map.of()));
        assertThrows(BusinessException.class, () -> service.contactStatus(3L, 5L, "ACTIVE"));
    }
}
