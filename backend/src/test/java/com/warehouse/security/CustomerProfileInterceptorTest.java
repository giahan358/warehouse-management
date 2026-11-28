package com.warehouse.security;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Optional;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

class CustomerProfileInterceptorTest {
    private final CustomerRepository customerRepository = mock(CustomerRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CustomerProfileInterceptor interceptor =
            new CustomerProfileInterceptor(customerRepository, userRepository);

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void requiresCustomerProfileBeforeCustomerBusinessRequests() {
        User user = new User();
        user.setId(15L);
        when(userRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.existsByUserId(15L)).thenReturn(false);
        authenticateCustomer();

        BusinessException exception = org.junit.jupiter.api.Assertions.assertThrows(
                BusinessException.class,
                () -> interceptor.preHandle(
                        mock(HttpServletRequest.class), mock(HttpServletResponse.class), new Object()));

        org.junit.jupiter.api.Assertions.assertEquals("CUSTOMER_PROFILE_REQUIRED", exception.getCode());
        verify(customerRepository).existsByUserId(15L);
    }

    @Test
    void allowsCustomerWithProfileAndNonCustomerRequests() throws Exception {
        User user = new User();
        user.setId(15L);
        when(userRepository.findByEmailIgnoreCase("customer@example.com")).thenReturn(Optional.of(user));
        when(customerRepository.existsByUserId(15L)).thenReturn(true);
        authenticateCustomer();
        assertTrue(interceptor.preHandle(
                mock(HttpServletRequest.class), mock(HttpServletResponse.class), new Object()));

        SecurityContextHolder.clearContext();
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        new SessionPrincipal("staff@example.com", UserRole.WAREHOUSE_STAFF),
                        "credentials",
                        java.util.List.of()));
        assertTrue(interceptor.preHandle(
                mock(HttpServletRequest.class), mock(HttpServletResponse.class), new Object()));
    }

    private void authenticateCustomer() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(
                        new SessionPrincipal("customer@example.com", UserRole.CUSTOMER),
                        "credentials",
                        java.util.List.of()));
    }
}
