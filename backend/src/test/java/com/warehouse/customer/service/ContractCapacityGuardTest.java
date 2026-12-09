package com.warehouse.customer.service;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.warehouse.common.exception.BusinessException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
class ContractCapacityGuardTest {
 private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
 private final ContractCapacityGuard guard=new ContractCapacityGuard(jdbc);
 private final LocalDate start=LocalDate.of(2027,1,1), end=start.plusMonths(12).minusDays(1);
 @Test void rejectsSellingMoreThanPhysicalCapacityButAllowsExactBoundary() {
  when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenReturn(new BigDecimal("6000"));
  when(jdbc.queryForList(contains("FROM customer_contracts"),any(Object[].class))).thenReturn(List.of(row("5500",start,end)));
  guard.ensureAvailable(new BigDecimal("500"),start,end,null);
  assertEquals("WAREHOUSE_CAPACITY_EXCEEDED",assertThrows(BusinessException.class,()->guard.ensureAvailable(new BigDecimal("501"),start,end,null)).getCode());
  verify(jdbc,times(2)).queryForObject(contains("warehouse_capacity_lock"),eq(Long.class));
 }
 @Test void doesNotAddNonConcurrentRenewalCommitmentsTogether() {
  when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenReturn(new BigDecimal("6000"));
  when(jdbc.queryForList(contains("FROM customer_contracts"),any(Object[].class))).thenReturn(List.of(row("5500",start,start.plusMonths(6).minusDays(1)),row("5500",start.plusMonths(6),end)));
  guard.ensureAvailable(new BigDecimal("500"),start,end,null);
 }
 @Test void noActiveSpaceCannotSellEvenTheSmallestPlan() {
  when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenReturn(BigDecimal.ZERO);
  assertThrows(BusinessException.class,()->guard.ensureAvailable(new BigDecimal("100"),start,end,null));
 }
 @Test void monthlyPeriodsKeepOriginalAnchorAfterShortMonths() {
  var anchor=LocalDate.of(2027,1,31);
  assertEquals(LocalDate.of(2027,2,27),RentalBillingService.cycleEnd(anchor,0));
  assertEquals(LocalDate.of(2027,3,30),RentalBillingService.cycleEnd(anchor,1));
 }
 private Map<String,Object> row(String capacity,LocalDate from,LocalDate to) {
  return Map.of("id",1L,"capacity_m3",new BigDecimal(capacity),"start_date",from,"end_date",to);
 }
}
