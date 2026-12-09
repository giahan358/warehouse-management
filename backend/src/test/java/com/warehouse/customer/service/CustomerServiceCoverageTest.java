package com.warehouse.customer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.CustomerFeeStatus;
import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.dto.CreateMyCustomerProfileRequest;
import com.warehouse.customer.dto.CustomerResponse;
import com.warehouse.customer.dto.UpdateCustomerRequest;
import com.warehouse.customer.dto.UpdateMyCustomerRequest;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerProjection;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.util.ReflectionTestUtils;

class CustomerServiceCoverageTest {
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CustomerServiceImpl service = new CustomerServiceImpl(customerRepository, userRepository, mock(ServicePlanService.class));

    @Test
    void customerSearchNormalizesFiltersAndPagination() {
        var pageable = PageRequest.of(0, 10);
        when(customerRepository.searchCustomers(
                        "Acme", ServicePackage.STANDARD.name(), CustomerFeeStatus.PAID.name(),
                        UserStatus.ACTIVE.name(), pageable))
                .thenReturn(Page.empty(pageable));

        var response = service.getCustomers("  Acme ", " standard ", "paid", "active", pageable);

        assertEquals(0, response.page());
        assertEquals(10, response.size());
        verify(customerRepository).searchCustomers(
                "Acme", "STANDARD", "PAID", "ACTIVE", pageable);
    }

    @Test
    void customerSearchRejectsInvalidFilterAndOversizedPage() {
        BusinessException invalidFilter = assertThrows(
                BusinessException.class,
                () -> service.getCustomers(null, "NOT_A_PACKAGE", null, null, PageRequest.of(0, 10)));
        BusinessException invalidPage = assertThrows(
                BusinessException.class,
                () -> service.getCustomers(null, null, null, null, PageRequest.of(0, 101)));

        assertEquals("INVALID_REQUEST", invalidFilter.getCode());
        assertEquals("INVALID_REQUEST", invalidPage.getCode());
        verify(customerRepository, never()).searchCustomers(any(), any(), any(), any(), any());
    }

    @Test
    void getMeReportsMissingCustomerProfile() {
        when(customerRepository.findCustomerDetailsByUserEmail("owner@example.com")).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(
                BusinessException.class, () -> service.getMe("owner@example.com"));

        assertEquals("CUSTOMER_PROFILE_NOT_FOUND", exception.getCode());
    }

    @Test
    void updateRejectsCapacityBelowStoredAndReservedVolume() {
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 3L);
        customer.setServicePackage(ServicePackage.STANDARD);
        customer.setCapacityM3(new BigDecimal("100"));
        when(customerRepository.findLockedById(3L)).thenReturn(Optional.of(customer));
        when(customerRepository.sumStoredVolume(3L)).thenReturn(new BigDecimal("98"));
        when(customerRepository.sumReservedInboundVolume(3L)).thenReturn(new BigDecimal("3"));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.update(3L, updateRequest(new BigDecimal("100"))));

        assertEquals("CAPACITY_EXCEEDED", exception.getCode());
        verify(customerRepository, never()).save(any(Customer.class));
    }

    @Test
    void updateAppliesTrimmedFieldsWhenCapacityIsSufficient() {
        Customer customer = new Customer();
        customer.setServicePackage(ServicePackage.STANDARD);
        customer.setCapacityM3(new BigDecimal("100"));
        ReflectionTestUtils.setField(customer, "id", 3L);
        when(customerRepository.findLockedById(3L)).thenReturn(Optional.of(customer));
        when(customerRepository.sumStoredVolume(3L)).thenReturn(new BigDecimal("8"));
        when(customerRepository.sumReservedInboundVolume(3L)).thenReturn(new BigDecimal("3"));
        CustomerProjection details = projection();
        when(customerRepository.findCustomerDetailsById(3L)).thenReturn(Optional.of(details));

        CustomerResponse response = service.update(3L, updateRequest(new BigDecimal("100")));

        assertEquals("Updated Business", customer.getBusinessName());
        assertEquals(new BigDecimal("100"), customer.getCapacityM3());
        assertEquals(CustomerFeeStatus.PAID, response.feeStatus());
        verify(customerRepository).save(customer);
    }

    @Test
    void selfServiceProfileCreationRequiresCustomerRoleAndSetsStandardCapacity() {
        User user = new User();
        user.setId(7L);
        user.setRole(UserRole.WAREHOUSE_STAFF);
        when(userRepository.findByEmailIgnoreCase("staff@example.com")).thenReturn(Optional.of(user));
        when(userRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(user));

        BusinessException forbidden = assertThrows(
                BusinessException.class,
                () -> service.createMe("staff@example.com", createMeRequest()));
        assertEquals("CUSTOMER_ROLE_REQUIRED", forbidden.getCode());
        verify(customerRepository, never()).saveAndFlush(any(Customer.class));

        user.setRole(UserRole.CUSTOMER);
        when(customerRepository.existsByUserId(7L)).thenReturn(false);
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        CustomerProjection details = projection();
        when(customerRepository.findCustomerDetailsById(null)).thenReturn(Optional.of(details));

        service.createMe("customer@example.com", createMeRequest());

        var captor = org.mockito.ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).saveAndFlush(captor.capture());
        assertEquals(ServicePackage.STANDARD, captor.getValue().getServicePackage());
        assertEquals(new BigDecimal("100"), captor.getValue().getCapacityM3());
    }

    @Test
    void selfServiceProfileCreationMapsDuplicateProfileRace() {
        User user = new User();
        user.setId(8L);
        user.setRole(UserRole.CUSTOMER);
        when(userRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.existsByUserId(8L)).thenReturn(false);
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(new org.springframework.dao.DataIntegrityViolationException(
                        "duplicate", new java.sql.SQLException("duplicate user_id", "23000", 1062)));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.createMe("customer@example.com", createMeRequest()));

        assertEquals("CUSTOMER_PROFILE_EXISTS", exception.getCode());
    }

    @Test
    void updateMeFindsCustomerThroughUserAndSavesProfileChanges() {
        User user = new User();
        user.setId(7L);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        Customer customer = new Customer();
        ReflectionTestUtils.setField(customer, "id", 3L);
        when(customerRepository.findByUserId(7L)).thenReturn(Optional.of(customer));
        CustomerProjection details = projection();
        when(customerRepository.findCustomerDetailsById(3L)).thenReturn(Optional.of(details));

        service.updateMe("owner@example.com", new UpdateMyCustomerRequest(
                " Updated ", " 0123456789 ", " Address ", " Rep ", " billing@example.com ",
                " Bank ", " 123 ", " Owner "));

        assertEquals("Updated", customer.getBusinessName());
        assertEquals("Bank", customer.getBankName());
        verify(customerRepository).save(customer);
    }

    private UpdateCustomerRequest updateRequest(BigDecimal capacity) {
        return new UpdateCustomerRequest(
                " Updated Business ", "0123456789", "Address", null, "Rep", "billing@example.com",
                ServicePackage.STANDARD, capacity, "Bank", "123", "Owner");
    }

    private CreateMyCustomerProfileRequest createMeRequest() {
        return new CreateMyCustomerProfileRequest(
                "Business", "0123456789", "Address", null, null, null, null, null, null);
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.EnumSource(ServicePackage.class)
    void customerChoosesPackageButCapacityIsAssignedByTheServer(ServicePackage plan) {
        User user = new User();
        user.setId(7L);
        user.setRole(UserRole.CUSTOMER);
        when(userRepository.findByEmailIgnoreCase("owner@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(invocation -> {
            Customer saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 9L);
            return saved;
        });
        CustomerProjection details = projection();
        when(customerRepository.findCustomerDetailsById(9L)).thenReturn(Optional.of(details));

        service.createMe("owner@example.com", new CreateMyCustomerProfileRequest(
                "Business", "0900000000", "Address", "0314892019", null, null, null, null, null, plan));

        var captor = org.mockito.ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).saveAndFlush(captor.capture());
        assertEquals(plan, captor.getValue().getServicePackage());
        assertEquals(plan.defaultCapacityM3(), captor.getValue().getCapacityM3());
    }

    private CustomerProjection projection() {
        CustomerProjection projection = mock(CustomerProjection.class);
        when(projection.getServicePackage()).thenReturn(ServicePackage.STANDARD.name());
        when(projection.getFeeStatus()).thenReturn(CustomerFeeStatus.PAID.name());
        when(projection.getAccountStatus()).thenReturn(UserStatus.ACTIVE.name());
        when(projection.getLoginMethod()).thenReturn(LoginMethod.EMAIL.name());
        when(projection.getCapacityM3()).thenReturn(new BigDecimal("100"));
        when(projection.getUsedM3()).thenReturn(BigDecimal.ZERO);
        when(projection.getReservedInboundM3()).thenReturn(BigDecimal.ZERO);
        return projection;
    }
}
