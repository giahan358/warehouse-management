package com.warehouse.customer.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.enums.UserRole;
import com.warehouse.customer.dto.CreateCustomerRequest;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.customer.repository.CustomerProjection;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

class CustomerServiceImplTest {
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CustomerServiceImpl service = new CustomerServiceImpl(customerRepository, userRepository, mock(ServicePlanService.class));

    @Test
    void rejectsAttachingCustomerProfileToStaffAccount() {
        User staff = new User();
        staff.setId(7L);
        staff.setRole(UserRole.WAREHOUSE_STAFF);
        when(userRepository.findById(7L)).thenReturn(Optional.of(staff));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(new CreateCustomerRequest(
                        7L, "Business", "0123456789", "Address", null, null, null, null, null)));

        assertEquals("INVALID_REQUEST", exception.getCode());
        verify(customerRepository, never()).save(any(Customer.class));
    }

    @Test
    void rejectsDuplicateCustomerProfile() {
        User customerUser = new User();
        customerUser.setId(8L);
        customerUser.setRole(UserRole.CUSTOMER);
        when(userRepository.findById(8L)).thenReturn(Optional.of(customerUser));
        when(customerRepository.existsByUserId(8L)).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(new CreateCustomerRequest(
                        8L, "Business", "0123456789", "Address", null, null, null, null, null)));

        assertEquals("CUSTOMER_PROFILE_EXISTS", exception.getCode());
        verify(customerRepository, never()).saveAndFlush(any(Customer.class));
    }

    @Test
    void defaultsNewProfileToStandardPackageAndConfiguredCapacity() {
        User customerUser = new User();
        customerUser.setId(9L);
        customerUser.setRole(UserRole.CUSTOMER);
        when(userRepository.findById(9L)).thenReturn(Optional.of(customerUser));
        when(customerRepository.existsByUserId(9L)).thenReturn(false);
        when(customerRepository.saveAndFlush(any(Customer.class))).thenAnswer(invocation -> invocation.getArgument(0));
        CustomerProjection projection = customerProjection();
        when(customerRepository.findCustomerDetailsById(null)).thenReturn(Optional.of(projection));

        service.create(new CreateCustomerRequest(
                9L, "  Business  ", "0123456789", " Address ", null, null, null, null, null));

        var captor = org.mockito.ArgumentCaptor.forClass(Customer.class);
        verify(customerRepository).saveAndFlush(captor.capture());
        assertEquals("Business", captor.getValue().getBusinessName());
        assertEquals(ServicePackage.STANDARD, captor.getValue().getServicePackage());
        assertEquals(new BigDecimal("100"), captor.getValue().getCapacityM3());
    }

    @Test
    void mapsConcurrentDuplicateProfileInsertToConflict() {
        User customerUser = new User();
        customerUser.setId(10L);
        customerUser.setRole(UserRole.CUSTOMER);
        when(userRepository.findById(10L)).thenReturn(Optional.of(customerUser));
        when(customerRepository.existsByUserId(10L)).thenReturn(false);
        when(customerRepository.saveAndFlush(any(Customer.class)))
                .thenThrow(new DataIntegrityViolationException(
                        "duplicate profile",
                        new SQLException("Duplicate entry for key 'customers.user_id'", "23000", 1062)));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(new CreateCustomerRequest(
                        10L, "Business", "0123456789", "Address", null, null, null, null, null)));

        assertEquals("CUSTOMER_PROFILE_EXISTS", exception.getCode());
    }

    private CustomerProjection customerProjection() {
        CustomerProjection projection = mock(CustomerProjection.class);
        when(projection.getServicePackage()).thenReturn(ServicePackage.STANDARD.name());
        when(projection.getFeeStatus()).thenReturn("PAID");
        when(projection.getAccountStatus()).thenReturn("ACTIVE");
        when(projection.getLoginMethod()).thenReturn("EMAIL");
        when(projection.getCapacityM3()).thenReturn(BigDecimal.ZERO);
        return projection;
    }
}
