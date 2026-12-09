package com.warehouse.customer.service;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import com.warehouse.common.enums.ServicePackage;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
class ServicePlanServiceTest {
 private final JdbcTemplate jdbc=mock(JdbcTemplate.class);
 private final ServicePlanService service=new ServicePlanService(jdbc,mock(CustomerRepository.class));
 @Test void publicPlansHaveFixedRentalPricesAndIncludeHandling() {
  var plans=service.list();
  assertEquals(List.of(100,500,1000),plans.stream().map(p->p.capacityM3().intValueExact()).toList());
  assertEquals(List.of(5000000,25000000,50000000),plans.stream().map(p->p.monthlyFee().unitPrice().intValueExact()).toList());
  assertTrue(plans.stream().allMatch(p->p.contractMonths()==12 && p.inboundFee()==null && p.outboundFee()==null));
 }
 @Test void initialContractAndInvoiceArePendingRatherThanAutomaticallyActive() {
  when(jdbc.queryForObject(contains("SUM(capacity_m3)"),eq(BigDecimal.class))).thenReturn(new BigDecimal("6000"));
  when(jdbc.queryForList(contains("FROM customer_contracts"),any(Object[].class))).thenReturn(List.of());
  when(jdbc.queryForObject(contains("WHERE contract_code"),eq(Long.class),any(Object[].class))).thenReturn(9L);
  Customer customer=mock(Customer.class);
  when(customer.getId()).thenReturn(1L); when(customer.getUserId()).thenReturn(2L);
  when(customer.getServicePackage()).thenReturn(ServicePackage.STANDARD); when(customer.getCapacityM3()).thenReturn(new BigDecimal("100"));
  service.startContract(customer);
  verify(jdbc).update(contains("'PENDING_PAYMENT'"),eq(1L),startsWith("HD-"),eq("STANDARD"),eq(new BigDecimal("100")),any(LocalDate.class),any(LocalDate.class),eq(2L),eq(new BigDecimal("5000000.00")),eq(new BigDecimal("8.00")),any(java.time.LocalDateTime.class));
  verify(jdbc).update(contains("INSERT INTO invoices"),any(Object[].class));
 }
}
