package com.warehouse.customer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.warehouse.common.enums.ServicePackage;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class BillingPackageResolverTest {
    @Test void previousMonthUsesThePackageBeforeAnUpgrade() {
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("service_package","PRO","start_date",LocalDate.of(2026,1,1))),
                List.of(Map.of("previous_package","STANDARD")));
        assertEquals(ServicePackage.STANDARD, BillingPackageResolver.resolve(jdbc,1L,
                LocalDate.of(2026,11,1),ServicePackage.PRO));
    }

    @Test void ApprovedUpgradeIsUsedForItsBillingMonthBeforeSchedulerRuns() {
        var jdbc=mock(JdbcTemplate.class);
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(
                List.of(Map.of("service_package","STANDARD","start_date",LocalDate.of(2026,1,1))),
                List.of(), List.of(Map.of("requested_package","PRO")));
        assertEquals(ServicePackage.PRO, BillingPackageResolver.resolve(jdbc,1L,
                LocalDate.of(2026,12,1),ServicePackage.STANDARD));
    }
}
