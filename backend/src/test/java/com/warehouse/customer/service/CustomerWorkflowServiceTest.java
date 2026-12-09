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
    void createContractRejectsInvalidPackage() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);

        assertThrows(BusinessException.class, () -> service.createContract(3L, Map.of("servicePackage", "INVALID"), "owner@example.com"));
        assertThrows(
                BusinessException.class,
                () -> service.createContract(
                        3L,
                        Map.of("servicePackage", "PREMIUM"),
                        "owner@example.com"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void createContractStartsPendingPaymentAndDoesNotActivateCustomerEarly() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("SUM(capacity_m3)"),eq(java.math.BigDecimal.class))).thenReturn(new java.math.BigDecimal("6000"));
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("WHERE contract_code"),eq(Long.class),any(Object[].class))).thenReturn(9L);
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",9L,"status","PENDING_PAYMENT"));
        var result=service.createContract(3L,Map.of("servicePackage","STANDARD"),"owner@example.com");
        assertEquals("PENDING_PAYMENT",result.get("status"));
        verify(jdbc,never()).update(eq("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?"),any(),any(),any());
    }

    @Test
    void renewalReservesTheNextTermAndRequiresItsFirstPayment() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        var old=Map.<String,Object>of("id",8L,"status","ACTIVE","start_date",Date.valueOf(LocalDate.now().minusMonths(11)),"end_date",Date.valueOf(LocalDate.now().plusDays(15)),"service_package","PRO","capacity_m3",new java.math.BigDecimal("500"));
        when(jdbc.queryForList(org.mockito.ArgumentMatchers.contains("WHERE customer_id=? AND id=?"),any(Object[].class))).thenReturn(List.of(old));
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("SUM(capacity_m3)"),eq(java.math.BigDecimal.class))).thenReturn(new java.math.BigDecimal("6000"));
        when(jdbc.queryForObject(org.mockito.ArgumentMatchers.contains("WHERE contract_code"),eq(Long.class),any(Object[].class))).thenReturn(10L);
        when(jdbc.queryForMap(anyString(),any(Object[].class))).thenReturn(Map.of("id",10L,"status","PENDING_PAYMENT"));
        var renewed=service.renew(3L,8L,Map.of(),"owner@example.com");
        assertEquals("PENDING_PAYMENT",renewed.get("status"));
        verify(jdbc).update("UPDATE customer_contracts SET previous_contract_id=? WHERE id=?",8L,10L);
    }

    @Test
    void renewRejectsExpiredContractEvenWhenClientSuppliesDates() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(3L))).thenReturn(1);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of(
                        "id", 8L,
                        "status", "ACTIVE",
                        "start_date", "2024-02-01",
                        "end_date", "2025-01-31",
                        "service_package", "STANDARD",
                        "capacity_m3", 100)),
                List.of(Map.of("id", 10L, "status", "ACTIVE")));

        assertThrows(BusinessException.class, () -> service.renew(3L, 8L,
                Map.of("startDate", "2025-02-01", "months", 6), "owner@example.com"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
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
