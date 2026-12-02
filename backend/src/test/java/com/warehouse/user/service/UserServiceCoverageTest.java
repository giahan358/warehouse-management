package com.warehouse.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.user.dto.CreateUserRequest;
import com.warehouse.user.dto.UpdateUserRequest;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.user.repository.UserSummaryProjection;
import com.warehouse.user.repository.UserWithOrganizationProjection;
import java.sql.SQLException;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserServiceCoverageTest {
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final UserServiceImpl service = new UserServiceImpl(userRepository, passwordEncoder);

    @Test
    void userSearchNormalizesKeywordAndEnumFilters() {
        var pageRequest = PageRequest.of(1, 5);
        when(userRepository.searchUsers(
                        "Ada",
                        UserRole.WAREHOUSE_STAFF.name(),
                        UserStatus.ACTIVE.name(),
                        LoginMethod.EMAIL.name(),
                        true,
                        pageRequest))
                .thenReturn(Page.empty(pageRequest));

        var result = service.getUsers(
                "  Ada  ", "warehouse_staff", "active", " email ", true, pageRequest);

        assertEquals(1, result.page());
        assertEquals(5, result.size());
        verify(userRepository).searchUsers(
                "Ada",
                UserRole.WAREHOUSE_STAFF.name(),
                UserStatus.ACTIVE.name(),
                LoginMethod.EMAIL.name(),
                true,
                pageRequest);
    }

    @Test
    void summaryAndPermissionMatrixExposeExpectedCountsAndRoles() {
        UserSummaryProjection summary = mock(UserSummaryProjection.class);
        when(summary.getTotalUsers()).thenReturn(12L);
        when(summary.getCustomerCount()).thenReturn(8L);
        when(summary.getStaffCount()).thenReturn(3L);
        when(summary.getLockedCount()).thenReturn(1L);
        when(userRepository.getSummary()).thenReturn(summary);

        var counts = service.getSummary();
        var matrix = service.getPermissionMatrix();

        assertEquals(12L, counts.totalUsers());
        assertEquals(8L, counts.customerCount());
        assertEquals(3L, counts.staffCount());
        assertEquals(1L, counts.lockedCount());
        assertEquals(6, matrix.groups().size());
        assertEquals(Boolean.FALSE, matrix.groups().get(0).roles().get(UserRole.WAREHOUSE_STAFF.name()));
    }

    @Test
    void missingUserReadIsReportedAsNotFound() {
        when(userRepository.findUserWithOrganizationById(404L)).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(BusinessException.class, () -> service.getById(404L));

        assertEquals("USER_NOT_FOUND", exception.getCode());
    }

    @Test
    void rejectsDuplicateEmailBeforeEncodingPassword() {
        when(userRepository.existsByEmailIgnoreCase("staff@example.com")).thenReturn(true);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(staffRequest(" Staff@Example.com ", "password123")));

        assertEquals("EMAIL_ALREADY_EXISTS", exception.getCode());
        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void rejectsPasswordExceedingBcryptUtf8ByteLimit() {
        when(userRepository.existsByEmailIgnoreCase("staff@example.com")).thenReturn(false);

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(staffRequest("staff@example.com", "é".repeat(37))));

        assertEquals("VALIDATION_ERROR", exception.getCode());
        verify(passwordEncoder, never()).encode(any());
        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    @Test
    void translatesConcurrentEmailUniqueConstraintViolation() {
        when(userRepository.existsByEmailIgnoreCase("staff@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(new DataIntegrityViolationException(
                "duplicate",
                new SQLException("Duplicate entry for key 'users.email'", "23000", 1062)));

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(staffRequest("staff@example.com", "password123")));

        assertEquals("EMAIL_ALREADY_EXISTS", exception.getCode());
    }

    @Test
    void reportsMissingCreatedProjectionInsteadOfReturningIncompleteUser() {
        when(userRepository.existsByEmailIgnoreCase("staff@example.com")).thenReturn(false);
        when(passwordEncoder.encode("password123")).thenReturn("encoded");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(userRepository.findUserWithOrganizationById(null)).thenReturn(Optional.empty());

        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(staffRequest("staff@example.com", "password123")));

        assertEquals("USER_NOT_FOUND", exception.getCode());
    }

    @Test
    void lockingAnotherAccountTrimsReasonAndReturnsUpdatedProjection() {
        User user = new User();
        user.setId(9L);
        user.setEmail("staff@example.com");
        when(userRepository.findById(9L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        UserWithOrganizationProjection projection = userProjection();
        when(projection.getStatus()).thenReturn(UserStatus.LOCKED.name());
        when(projection.getLockReason()).thenReturn("Policy violation");
        when(userRepository.findUserWithOrganizationById(9L)).thenReturn(Optional.of(projection));

        var response = service.updateStatus(
                9L,
                new UpdateUserRequest(UserStatus.LOCKED, "  Policy violation  "),
                "admin@example.com");

        assertEquals(UserStatus.LOCKED, user.getStatus());
        assertEquals("Policy violation", user.getLockReason());
        assertEquals(UserStatus.LOCKED, response.status());
        verify(userRepository).save(user);
    }

    private CreateUserRequest staffRequest(String email, String password) {
        return new CreateUserRequest("Warehouse Staff", email, UserRole.WAREHOUSE_STAFF, null, password);
    }

    private UserWithOrganizationProjection userProjection() {
        UserWithOrganizationProjection projection = mock(UserWithOrganizationProjection.class);
        when(projection.getRole()).thenReturn(UserRole.WAREHOUSE_STAFF.name());
        when(projection.getStatus()).thenReturn(UserStatus.ACTIVE.name());
        when(projection.getLoginMethod()).thenReturn(LoginMethod.EMAIL.name());
        return projection;
    }
}
