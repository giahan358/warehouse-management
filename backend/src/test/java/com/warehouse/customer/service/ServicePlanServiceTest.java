package com.warehouse.customer.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class ServicePlanServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final ServicePlanService service = new ServicePlanService(jdbc, mock(CustomerRepository.class));

    @Test
    void listsAllPackagesWithoutInventingPricesWhenNoTariffIsConfigured() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        var plans = service.list();

        assertEquals(List.of(ServicePackage.STANDARD, ServicePackage.PRO, ServicePackage.ENTERPRISE),
                plans.stream().map(plan -> plan.code()).toList());
        assertEquals(List.of(new BigDecimal("100"), new BigDecimal("500"), new BigDecimal("1500")),
                plans.stream().map(plan -> plan.capacityM3()).toList());
        assertTrue(plans.stream().allMatch(plan -> plan.monthlyFee() == null && plan.contractMonths() == 12));
    }

    @Test
    void specificPackagePriceOverridesSharedPriceButDailyStorageIsNotAMonthlyFee() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of(
                tariff(1L, null, "STORAGE", "tháng", "100"),
                tariff(2L, "PRO", "STORAGE", "m3/ngày", "20"),
                tariff(3L, "PRO", "STORAGE", "tháng", "200"),
                tariff(4L, null, "INBOUND", "kiện", "10"),
                tariff(5L, "ENTERPRISE", "OUTBOUND", "kiện", "30")));

        var plans = service.list();

        assertEquals(1L, plans.get(0).monthlyFee().tariffId());
        assertEquals(3L, plans.get(1).monthlyFee().tariffId());
        assertEquals(4L, plans.get(1).inboundFee().tariffId());
        assertNull(plans.get(1).outboundFee());
        assertEquals(5L, plans.get(2).outboundFee().tariffId());
    }

    @Test
    void newCustomerContractUsesTheServerAssignedPlanAndTwelveMonthTerm() {
        Customer customer = new Customer();
        customer.setUserId(7L);
        customer.setServicePackage(ServicePackage.PRO);
        customer.setCapacityM3(new BigDecimal("500"));
        org.springframework.test.util.ReflectionTestUtils.setField(customer, "id", 9L);

        service.startContract(customer);

        var start = org.mockito.ArgumentCaptor.forClass(LocalDate.class);
        var end = org.mockito.ArgumentCaptor.forClass(LocalDate.class);
        verify(jdbc).update(anyString(), eq(9L), startsWith("HD-"), eq("PRO"), eq(new BigDecimal("500")),
                start.capture(), end.capture(), eq(7L));
        assertEquals(start.getValue().plusMonths(12).minusDays(1), end.getValue());
    }

    private Map<String, Object> tariff(Long id, String plan, String type, String unit, String price) {
        Map<String, Object> row = new HashMap<>();
        row.put("id", id); row.put("service_package", plan); row.put("service_type", type);
        row.put("name", type); row.put("unit", unit); row.put("unit_price", new BigDecimal(price));
        return row;
    }
}
