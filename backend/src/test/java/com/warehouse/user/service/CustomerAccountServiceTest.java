package com.warehouse.user.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.dto.CreateCustomerRequest;
import com.warehouse.customer.service.CustomerService;
import com.warehouse.user.dto.CreateCustomerAccountRequest;
import com.warehouse.user.dto.UserResponse;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;

class CustomerAccountServiceTest {
    final UserRepository users = mock(UserRepository.class);
    final CustomerService customers = mock(CustomerService.class);
    final UserService reader = mock(UserService.class);
    final PasswordEncoder passwords = mock(PasswordEncoder.class);
    final CustomerAccountService service = new CustomerAccountService(users,customers,reader,passwords);
    final CreateCustomerAccountRequest request = new CreateCustomerAccountRequest(" Đại diện "," OWNER@EXAMPLE.COM ",
            "Customer123","Doanh nghiệp","0900000000","TP.HCM","0312345678",ServicePackage.PRO);

    @Test void createsAnEncodedCustomerAccountAndProfileWithServerDefinedCapacity() {
        when(users.lockByEmailForVerification("owner@example.com")).thenReturn(Optional.empty());
        when(passwords.encode("Customer123")).thenReturn("encoded");
        when(users.saveAndFlush(any(User.class))).thenAnswer(invocation -> {
            User user = invocation.getArgument(0); user.setId(5L); return user;
        });
        UserResponse response = mock(UserResponse.class);
        when(reader.getById(5L)).thenReturn(response);
        var result = service.create(request);
        assertFalse(result.accountAlreadyExisted()); assertSame(response,result.account());
        var user = ArgumentCaptor.forClass(User.class);
        verify(users).saveAndFlush(user.capture());
        assertEquals(UserRole.CUSTOMER,user.getValue().getRole());
        assertEquals(UserStatus.ACTIVE,user.getValue().getStatus());
        assertEquals(LoginMethod.EMAIL,user.getValue().getLoginMethod());
        assertEquals("owner@example.com",user.getValue().getEmail());
        assertEquals("Đại diện",user.getValue().getFullName());
        assertEquals("encoded",user.getValue().getPasswordHash());
        var profile = ArgumentCaptor.forClass(CreateCustomerRequest.class);
        verify(customers).create(profile.capture());
        assertEquals(5L,profile.getValue().userId()); assertEquals(ServicePackage.PRO,profile.getValue().servicePackage());
        assertEquals(new BigDecimal("500"),profile.getValue().capacityM3());
        assertEquals("owner@example.com",profile.getValue().billingEmail());
    }

    @Test void linkingAnExistingCustomerNeverResetsItsCredentials() {
        User user = new User(); user.setId(5L); user.setRole(UserRole.CUSTOMER); user.setStatus(UserStatus.ACTIVE); user.setPasswordHash("existing-hash");
        when(users.lockByEmailForVerification("owner@example.com")).thenReturn(Optional.of(user));
        var result = service.create(request);
        assertTrue(result.accountAlreadyExisted()); assertEquals("existing-hash",user.getPasswordHash());
        verifyNoInteractions(passwords); verify(users,never()).saveAndFlush(any(User.class));
        verify(customers).create(any(CreateCustomerRequest.class));
    }

    @ParameterizedTest @CsvSource({"ADMIN,ACTIVE", "WAREHOUSE_STAFF,ACTIVE", "CUSTOMER,LOCKED"})
    void cannotAttachProfilesToStaffOrLockedAccounts(UserRole role, UserStatus status) {
        User user = new User(); user.setRole(role); user.setStatus(status);
        when(users.lockByEmailForVerification("owner@example.com")).thenReturn(Optional.of(user));
        assertEquals("EMAIL_ALREADY_EXISTS",assertThrows(BusinessException.class,()->service.create(request)).getCode());
        verifyNoInteractions(customers,passwords);
    }

    @Test void profileFailureIsPropagatedToTheTransactionalCaller() {
        User user = new User(); user.setId(5L); user.setRole(UserRole.CUSTOMER); user.setStatus(UserStatus.ACTIVE);
        when(users.lockByEmailForVerification("owner@example.com")).thenReturn(Optional.of(user));
        when(customers.create(any(CreateCustomerRequest.class))).thenThrow(new BusinessException(HttpStatus.CONFLICT,"CUSTOMER_PROFILE_EXISTS","Profile exists"));
        assertEquals("CUSTOMER_PROFILE_EXISTS",assertThrows(BusinessException.class,()->service.create(request)).getCode());
        verifyNoInteractions(reader);
    }
}
