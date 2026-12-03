package com.warehouse.dashboard.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.exception.ResourceNotFoundException;
import com.warehouse.dashboard.dto.AdminDashboardResponse;
import com.warehouse.dashboard.dto.CustomerOperationResponse;
import com.warehouse.dashboard.dto.DashboardFlowPoint;
import com.warehouse.dashboard.dto.DashboardTaskResponse;
import com.warehouse.dashboard.dto.StaffDashboardResponse;
import com.warehouse.dashboard.dto.TenantUsageResponse;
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
    void dailyFlowUsesDefaultGranularityAndFillsMissingDatesWithZero() {
        LocalDate from = LocalDate.of(2026, 11, 23);
        LocalDate to = from.plusDays(1);
        when(repository.getFlow(from, to)).thenReturn(List.of(
                new DashboardFlowPoint(from, new BigDecimal("2"), BigDecimal.ONE)));

        List<DashboardFlowPoint> result = service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                .getAdminFlow(from, to, null);

        assertEquals(2, result.size());
        assertEquals(from, result.get(0).date());
        assertEquals(to, result.get(1).date());
        assertEquals(BigDecimal.ZERO, result.get(1).inboundQuantity());
        assertEquals(BigDecimal.ZERO, result.get(1).outboundQuantity());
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
    void adminOverviewDelegatesWithBusinessDayAndMonthBoundaries() {
        LocalDate today = LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh"));
        LocalDate firstDay = today.withDayOfMonth(1);
        AdminDashboardResponse expected = new AdminDashboardResponse(BigDecimal.TEN, BigDecimal.ONE,
                new BigDecimal("10.00"), 2, 1, 3, 4, 5, BigDecimal.ZERO, BigDecimal.ZERO, 6, 7);
        when(repository.getAdminOverview(eq(today.atStartOfDay()), eq(today.plusDays(1).atStartOfDay()),
                eq(firstDay.atStartOfDay()), eq(firstDay.plusMonths(1).atStartOfDay()))).thenReturn(expected);

        assertEquals(expected, service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO).getAdminOverview());
        verify(repository).getAdminOverview(today.atStartOfDay(), today.plusDays(1).atStartOfDay(),
                firstDay.atStartOfDay(), firstDay.plusMonths(1).atStartOfDay());
    }

    @Test
    void tenantUsageDelegatesRepositoryResults() {
        TenantUsageResponse tenant = new TenantUsageResponse(8L, "Acme", new BigDecimal("3.0"),
                new BigDecimal("100.0"), new BigDecimal("3.00"), null);
        when(repository.getTenantUsage()).thenReturn(List.of(tenant));

        assertEquals(List.of(tenant), service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO).getTenantUsage());
    }

    @Test
    void staffOverviewUsesRepositoryResult() {
        StaffDashboardResponse expected = new StaffDashboardResponse(1, 2, 3, 4, 5, "day");
        when(repository.getStaffOverview(any(), any())).thenReturn(expected);

        assertEquals(expected, service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO).getStaffOverview());
        verify(repository).getStaffOverview(any(), any());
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
    void customerOperationsUseOwnCustomerAndReturnPageMetadata() throws Exception {
        User account = new User();
        account.setId(5L);
        Customer customer = customerWithId(8L, 5L);
        CustomerOperationResponse operation = new CustomerOperationResponse("OUTBOUND", "OUT-12",
                LocalDate.now().atStartOfDay(), 2, new BigDecimal("4"), "DELIVERED", false);
        when(users.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.of(customer));
        when(repository.getCustomerOperations(8L, 2, 2))
                .thenReturn(new DashboardRepository.CustomerOperationsPage(List.of(operation), 3));

        var result = service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                .getCustomerOperations("owner@example.com", PageRequest.of(1, 2));

        assertEquals(1, result.page());
        assertEquals(2, result.size());
        assertEquals(3L, result.totalElements());
        assertEquals(2, result.totalPages());
        assertEquals(operation, result.content().getFirst());
        verify(repository).getCustomerOperations(8L, 2, 2);
    }

    @Test
    void customerOperationsRejectMissingAccountBeforeRepositoryCall() {
        when(users.findByEmailIgnoreCase("missing@example.com")).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class,
                () -> service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                        .getCustomerOperations("missing@example.com", PageRequest.of(0, 10)));

        assertEquals("UNAUTHENTICATED", exception.getCode());
        verifyNoInteractions(repository);
    }

    @Test
    void customerOperationsRejectAccountWithoutCustomerProfile() {
        User account = new User();
        account.setId(5L);
        when(users.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(account));
        when(customers.findByUserId(5L)).thenReturn(Optional.empty());

        assertThrows(ResourceNotFoundException.class,
                () -> service(BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO)
                        .getCustomerOperations("staff@example.com", PageRequest.of(0, 10)));
        verifyNoInteractions(repository);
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

    private Customer customerWithId(Long customerId, Long userId) throws Exception {
        Customer customer = new Customer();
        customer.setUserId(userId);
        Field idField = Customer.class.getDeclaredField("id");
        idField.setAccessible(true);
        idField.set(customer, customerId);
        return customer;
    }

    private DashboardServiceImpl service(BigDecimal a, BigDecimal b, BigDecimal c) {
        return new DashboardServiceImpl(repository, customers, users, a, b, c);
    }
}
