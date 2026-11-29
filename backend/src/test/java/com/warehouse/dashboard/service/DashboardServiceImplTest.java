package com.warehouse.dashboard.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.dashboard.dto.DashboardFlowPoint;
import com.warehouse.dashboard.dto.DashboardTaskResponse;
import com.warehouse.dashboard.dto.ZoneUsageResponse;
import com.warehouse.dashboard.repository.DashboardRepository;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.customer.model.Customer;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.lang.reflect.Field;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.PageRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class DashboardServiceImplTest {
    @Mock private DashboardRepository repository;
    @Mock private CustomerRepository customers;
    @Mock private UserRepository users;

    @Test
    void groupsDailyFlowByIsoMondayWhenWeekGranularityIsRequested() {
        LocalDate monday = LocalDate.of(2026, 11, 23);
        when(repository.getFlow(monday, monday.plusDays(1))).thenReturn(List.of(
                new DashboardFlowPoint(monday, new BigDecimal("3"), BigDecimal.ONE),
                new DashboardFlowPoint(monday.plusDays(1), new BigDecimal("4"), new BigDecimal("2"))));
        DashboardServiceImpl service = service(BigDecimal.TEN, BigDecimal.ZERO, BigDecimal.ZERO);

        List<DashboardFlowPoint> result = service.getAdminFlow(monday, monday.plusDays(1), "week");

        assertEquals(1, result.size());
        assertEquals(monday, result.getFirst().date());
        assertEquals(new BigDecimal("7"), result.getFirst().inboundQuantity());
        assertEquals(new BigDecimal("3"), result.getFirst().outboundQuantity());
    }

    @Test
    void computesZoneOccupancyAndLeavesPercentNullWhenCapacityIsNotConfigured() {
        when(repository.getZoneUsage()).thenReturn(List.of(
                new ZoneUsageResponse("A", new BigDecimal("2.50"), BigDecimal.ZERO, null),
                new ZoneUsageResponse("D", new BigDecimal("4"), BigDecimal.ZERO, null)));
        DashboardServiceImpl service = service(new BigDecimal("10"), BigDecimal.ZERO, BigDecimal.ZERO);

        List<ZoneUsageResponse> result = service.getZoneUsage();

        ZoneUsageResponse zoneA = result.stream().filter(zone -> zone.zone().equals("A")).findFirst().orElseThrow();
        ZoneUsageResponse zoneD = result.stream().filter(zone -> zone.zone().equals("D")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("25.00"), zoneA.usedPercent());
        assertNull(zoneD.usedPercent());
        assertEquals(4, result.size());
    }

    @Test
    void rejectsUnsupportedGranularity() {
        DashboardServiceImpl service = service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service.getAdminFlow(LocalDate.now(), LocalDate.now(), "month"));
    }

    @Test
    void customerOverviewUsesAuthenticatedCustomersOwnId() throws Exception {
        User account = new User();
        account.setId(5L);
        Customer customer = new Customer();
        customer.setUserId(5L);
        Field customerId = Customer.class.getDeclaredField("id");
        customerId.setAccessible(true);
        customerId.set(customer, 8L);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));

        service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO).getCustomerOverview("owner@example.com");

        verify(repository).getCustomerOverview(8L);
    }

    @Test
    void rejectsTaskPageSizeAboveApiLimit() {
        DashboardServiceImpl service = service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        org.junit.jupiter.api.Assertions.assertThrows(BusinessException.class,
                () -> service.getStaffTasks(PageRequest.of(0, 101)));
    }

    @Test
    void staffTaskQueueReturnsRequestedPageAndEmptyOutOfRangePage() {
        var pageable = PageRequest.of(1, 2);
        DashboardTaskResponse task = new DashboardTaskResponse("OUTBOUND", "OUTBOUND_ORDER", 12L,
                "OUT-12", "Acme", "Dock A", null, "PENDING");
        when(repository.getStaffTasks(2, 2)).thenReturn(List.of(task));
        when(repository.countStaffTasks()).thenReturn(3L);
        DashboardServiceImpl service = service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);

        var result = service.getStaffTasks(pageable);

        assertEquals(1, result.page());
        assertEquals(2, result.size());
        assertEquals(3L, result.totalElements());
        assertEquals(2, result.totalPages());
        assertEquals(task, result.content().getFirst());

        var beyondLastPage = PageRequest.of(4, 2);
        when(repository.getStaffTasks(2, 8)).thenReturn(List.of());
        var empty = service.getStaffTasks(beyondLastPage);
        assertEquals(4, empty.page());
        assertEquals(0, empty.content().size());
        assertEquals(2, empty.totalPages());
    }

    private DashboardServiceImpl service(BigDecimal a, BigDecimal b, BigDecimal c) {
        return new DashboardServiceImpl(repository, customers, users, a, b, c);
    }
}
