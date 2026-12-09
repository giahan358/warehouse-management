package com.warehouse.customer.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerProjection;
import com.warehouse.customer.repository.CustomerRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/** Legacy requests must remain safe while prepaid contracts keep their agreed package. */
class CustomerPlanChangeServiceTest {
    final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    final CustomerRepository customers = mock(CustomerRepository.class);
    final CustomerProjection customer = mock(CustomerProjection.class);
    final CustomerPlanChangeService service = new CustomerPlanChangeService(jdbc,customers);
    final LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
    final LocalDate effective = today.plusMonths(1).withDayOfMonth(1);
    final Map<String,Object> request = Map.of("id",10L,"customer_id",2L,"status","PENDING","requested_package","PRO");

    @BeforeEach void defaults() {
        when(customers.findCustomerDetailsByUserEmail("owner@example.com")).thenReturn(Optional.of(customer));
        when(customer.getId()).thenReturn(2L);
        when(customer.getCapacityM3()).thenReturn(new BigDecimal("100"));
        when(customer.getServicePackage()).thenReturn("STANDARD");
        when(jdbc.queryForObject(contains("billing_mode='PREPAID'"),eq(Integer.class),eq(2L))).thenReturn(0);
        when(jdbc.queryForObject(contains("status IN ('PENDING','APPROVED')"),eq(Integer.class),eq(2L))).thenReturn(0);
        when(jdbc.queryForList(contains("WHERE id=? FOR UPDATE"),eq(10L))).thenReturn(List.of(request));
        when(jdbc.queryForMap(anyString(),eq(10L))).thenReturn(request);
        when(jdbc.queryForObject(contains("capacity_m3 FROM customers"),eq(BigDecimal.class),eq(2L))).thenReturn(new BigDecimal("100"));
        contracts(effective.plusMonths(8));
    }

    void contracts(Object end) {
        when(jdbc.queryForList(contains("ORDER BY start_date DESC,id DESC LIMIT 1"),eq(2L),eq(today),eq(today)))
                .thenReturn(List.of(Map.of("id",3L,"end_date",end)));
    }

    void code(String code, Runnable action) {
        assertEquals(code,assertThrows(BusinessException.class,action::run).getCode());
    }

    @Test void missingProfileCannotReadOrSubmitRequests() {
        when(customers.findCustomerDetailsByUserEmail(anyString())).thenReturn(Optional.empty());
        code("CUSTOMER_PROFILE_NOT_FOUND",()->service.mine("missing@example.com"));
        code("CUSTOMER_PROFILE_NOT_FOUND",()->service.requestUpgrade("missing@example.com",ServicePackage.PRO));
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }

    @Test void prepaidContractCannotBeUpgradedMidTerm() {
        when(jdbc.queryForObject(contains("billing_mode='PREPAID'"),eq(Integer.class),eq(2L))).thenReturn(1);
        code("INVALID_PLAN_CHANGE",()->service.requestUpgrade("owner@example.com",ServicePackage.PRO));
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }

    @Test void rejectsSameOrSmallerCapacityAndDuplicatePendingRequests() {
        code("INVALID_PLAN_CHANGE",()->service.requestUpgrade("owner@example.com",ServicePackage.STANDARD));
        when(jdbc.queryForObject(contains("status IN ('PENDING','APPROVED')"),eq(Integer.class),eq(2L))).thenReturn(1);
        code("PLAN_CHANGE_ALREADY_PENDING",()->service.requestUpgrade("owner@example.com",ServicePackage.PRO));
    }

    @Test void requestNeedsAnActiveContractCoveringItsEffectiveDate() {
        when(jdbc.queryForList(contains("ORDER BY start_date DESC,id DESC LIMIT 1"),eq(2L),eq(today),eq(today)))
                .thenReturn(List.of());
        code("ACTIVE_CONTRACT_REQUIRED",()->service.requestUpgrade("owner@example.com",ServicePackage.PRO));
        contracts(effective.minusDays(1));
        code("UPGRADE_REQUIRES_RENEWAL",()->service.requestUpgrade("owner@example.com",ServicePackage.PRO));
    }

    @ParameterizedTest @ValueSource(ints={0,1,2})
    void legacyRequestAcceptsJdbcDateRepresentationsAndPreservesOwner(int kind) {
        LocalDate end = effective.plusMonths(8);
        contracts(kind==0 ? end : kind==1 ? java.sql.Date.valueOf(end) : end.toString());
        if (kind==1) when(jdbc.queryForObject(contains("billing_mode='PREPAID'"),eq(Integer.class),eq(2L))).thenReturn(null);
        if (kind==2) when(jdbc.queryForObject(contains("status IN ('PENDING','APPROVED')"),eq(Integer.class),eq(2L))).thenReturn(null);
        when(jdbc.queryForObject("SELECT LAST_INSERT_ID()",Long.class)).thenReturn(10L);
        assertSame(request,service.requestUpgrade("owner@example.com",ServicePackage.PRO));
        verify(jdbc).update(contains("INSERT INTO customer_plan_change_requests"),eq(2L),eq("PRO"),eq("STANDARD"),eq("owner@example.com"),any(LocalDateTime.class));
    }

    @Test void mineAndPendingReturnTheMatchingRequestRows() {
        when(jdbc.queryForList(contains("WHERE r.customer_id=?"),eq(2L))).thenReturn(List.of(request));
        when(jdbc.queryForList(contains("WHERE r.status='PENDING'"))).thenReturn(List.of(request));
        assertEquals(List.of(request),service.mine("owner@example.com"));
        assertEquals(List.of(request),service.pending());
    }

    @Test void cannotDecideAnUnknownOrAlreadyProcessedRequest() {
        when(jdbc.queryForList(contains("WHERE id=? FOR UPDATE"),eq(10L))).thenReturn(List.of());
        code("PLAN_CHANGE_NOT_FOUND",()->service.decide(10L,"APPROVE","admin@example.com"));
        when(jdbc.queryForList(contains("WHERE id=? FOR UPDATE"),eq(10L))).thenReturn(List.of(Map.of("status","APPROVED")));
        code("PLAN_CHANGE_ALREADY_DECIDED",()->service.decide(10L,"REJECT","admin@example.com"));
    }

    @ParameterizedTest @NullSource @ValueSource(strings={"", "WAIT"})
    void invalidDecisionsDoNotWriteAnything(String decision) {
        code("INVALID_PLAN_CHANGE",()->service.decide(10L,decision,"admin@example.com"));
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }

    @Test void rejectionHasNoEffectiveDateAndDoesNotChangeTheContract() {
        assertSame(request,service.decide(10L," reject ","admin@example.com"));
        verify(jdbc).update(contains("UPDATE customer_plan_change_requests"),eq("REJECTED"),isNull(),eq("admin@example.com"),any(LocalDateTime.class),eq(10L));
        verify(jdbc,never()).update(contains("UPDATE customer_contracts"),any(Object[].class));
    }

    @ParameterizedTest @ValueSource(booleans={true,false})
    void approvalStartsNextMonthAndHandlesAnUnsetCurrentCapacity(boolean missingCapacity) {
        if (missingCapacity) when(jdbc.queryForObject(contains("capacity_m3 FROM customers"),eq(BigDecimal.class),eq(2L))).thenReturn(null);
        assertSame(request,service.decide(10L," approve ","admin@example.com"));
        verify(jdbc).update(contains("UPDATE customer_plan_change_requests"),eq("APPROVED"),eq(effective),eq("admin@example.com"),any(LocalDateTime.class),eq(10L));
    }

    @Test void approvalRevalidatesCapacityAndContractInsteadOfTrustingTheOldRequest() {
        when(jdbc.queryForObject(contains("capacity_m3 FROM customers"),eq(BigDecimal.class),eq(2L))).thenReturn(new BigDecimal("500"));
        code("INVALID_PLAN_CHANGE",()->service.decide(10L,"APPROVE","admin@example.com"));
        when(jdbc.queryForObject(contains("capacity_m3 FROM customers"),eq(BigDecimal.class),eq(2L))).thenReturn(BigDecimal.ZERO);
        when(jdbc.queryForList(contains("ORDER BY start_date DESC,id DESC LIMIT 1"),eq(2L),eq(today),eq(today))).thenReturn(List.of());
        code("ACTIVE_CONTRACT_REQUIRED",()->service.decide(10L,"APPROVE","admin@example.com"));
        contracts(effective.minusDays(1).toString());
        code("UPGRADE_REQUIRES_RENEWAL",()->service.decide(10L,"APPROVE","admin@example.com"));
    }

    void dueUpgrade() {
        when(jdbc.queryForList(contains("WHERE status='APPROVED'"),eq(today))).thenReturn(List.of(
                Map.of("id",10L,"customer_id",2L,"requested_package","PRO","effective_date",today)));
        when(jdbc.queryForList(contains("SELECT id,start_date,end_date"),eq(2L),eq(today),eq(today))).thenReturn(List.of(
                Map.of("id",3L,"start_date",today.minusMonths(1),"end_date",today.plusMonths(8))));
        when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenReturn(new BigDecimal("6000"));
        when(jdbc.update(contains("UPDATE customer_contracts"),eq("PRO"),eq(new BigDecimal("500")),eq(2L),eq(today),eq(today))).thenReturn(1);
    }

    @Test void scheduledUpgradeUpdatesBothContractAndCustomerAfterTheCapacityCheck() {
        dueUpgrade();
        service.applyApprovedUpgrades();
        var ordered = inOrder(jdbc);
        ordered.verify(jdbc).queryForObject(contains("warehouse_capacity_lock"),eq(Long.class));
        ordered.verify(jdbc).update(contains("UPDATE customer_contracts"),eq("PRO"),eq(new BigDecimal("500")),eq(2L),eq(today),eq(today));
        ordered.verify(jdbc).update("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?","PRO",new BigDecimal("500"),2L);
        ordered.verify(jdbc).update("UPDATE customer_plan_change_requests SET status='APPLIED' WHERE id=?",10L);
    }

    @Test void fullWarehouseLeavesTheRequestPendingForAnotherAttempt() {
        dueUpgrade();
        when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenReturn(BigDecimal.ZERO);
        service.applyApprovedUpgrades();
        verify(jdbc,never()).update(contains("UPDATE customers"),any(Object[].class));
        verify(jdbc,never()).update(contains("status='APPLIED'"),any(Object[].class));
    }

    @Test void anUnexpectedCapacityErrorIsNotSilentlySwallowed() {
        dueUpgrade();
        when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenThrow(
                new BusinessException(HttpStatus.CONFLICT,"CAPACITY_STATE_INVALID","Invalid capacity state"));
        code("CAPACITY_STATE_INVALID",service::applyApprovedUpgrades);
    }

    @Test void anExpiredContractDoesNotChangeTheCustomerPackage() {
        dueUpgrade();
        when(jdbc.update(contains("UPDATE customer_contracts"),eq("PRO"),eq(new BigDecimal("500")),eq(2L),eq(today),eq(today))).thenReturn(0);
        service.applyApprovedUpgrades();
        verify(jdbc,never()).update(contains("UPDATE customers"),any(Object[].class));
    }

    @Test void schedulerDoesNothingWhenThereAreNoDueRequests() {
        service.applyApprovedUpgrades();
        verify(jdbc,never()).update(anyString(),any(Object[].class));
    }
}
