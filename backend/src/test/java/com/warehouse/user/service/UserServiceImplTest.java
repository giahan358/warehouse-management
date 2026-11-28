package com.warehouse.user.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.user.dto.CreateUserRequest;
import com.warehouse.user.dto.UpdateUserRequest;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.user.repository.UserWithOrganizationProjection;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

class UserServiceImplTest {
    private final UserRepository userRepository = mock(UserRepository.class);
    private final PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
    private final UserServiceImpl service = new UserServiceImpl(userRepository, passwordEncoder);

    @Test
    void createsStaffWithNormalizedEmailAndEncodedPassword() {
        when(passwordEncoder.encode("password123")).thenReturn("bcrypt-hash");
        when(userRepository.saveAndFlush(any(User.class))).thenAnswer(invocation -> invocation.getArgument(0));
        UserWithOrganizationProjection projection = userProjection();
        when(userRepository.findUserWithOrganizationById(null)).thenReturn(Optional.of(projection));

        service.create(new CreateUserRequest(
                "  Warehouse Staff  ",
                "  Staff@Example.com ",
                UserRole.WAREHOUSE_STAFF,
                " 0123456789 ",
                "password123"));

        var captor = org.mockito.ArgumentCaptor.forClass(User.class);
        verify(userRepository).saveAndFlush(captor.capture());
        User created = captor.getValue();
        assertEquals("Warehouse Staff", created.getFullName());
        assertEquals("staff@example.com", created.getEmail());
        assertEquals(UserRole.WAREHOUSE_STAFF, created.getRole());
        assertEquals(UserStatus.ACTIVE, created.getStatus());
        assertEquals("bcrypt-hash", created.getPasswordHash());
        assertEquals("0123456789", created.getPhone());
        verify(passwordEncoder).encode("password123");
    }

    @Test
    void rejectsCreatingAdminThroughStaffEndpoint() {
        BusinessException exception = assertThrows(
                BusinessException.class,
                () -> service.create(new CreateUserRequest(
                        "Administrator", "admin@example.com", UserRole.ADMIN, null, "password123")));

        assertEquals("INVALID_REQUEST", exception.getCode());
        verify(userRepository, never()).saveAndFlush(any(User.class));
        verify(passwordEncoder, never()).encode(any());
    }

    @Test
    void requiresLockReasonAndPreventsAdminFromLockingSelf() {
        User user = new User();
        user.setEmail("admin@example.com");
        when(userRepository.findById(3L)).thenReturn(Optional.of(user));

        BusinessException noReason = assertThrows(
                BusinessException.class,
                () -> service.updateStatus(
                        3L, new UpdateUserRequest(UserStatus.LOCKED, " "), "another-admin@example.com"));
        BusinessException selfLock = assertThrows(
                BusinessException.class,
                () -> service.updateStatus(
                        3L, new UpdateUserRequest(UserStatus.LOCKED, "Policy"), "ADMIN@example.com"));

        assertEquals("VALIDATION_ERROR", noReason.getCode());
        assertEquals("CANNOT_LOCK_SELF", selfLock.getCode());
        verify(userRepository, never()).save(any(User.class));
    }

    @Test
    void unlockingAccountClearsLockReason() {
        User user = new User();
        user.setId(3L);
        user.setEmail("staff@example.com");
        user.setStatus(UserStatus.LOCKED);
        user.setLockReason("Policy");
        when(userRepository.findById(3L)).thenReturn(Optional.of(user));
        when(userRepository.save(user)).thenReturn(user);
        UserWithOrganizationProjection projection = userProjection();
        when(projection.getStatus()).thenReturn(UserStatus.ACTIVE.name());
        when(userRepository.findUserWithOrganizationById(3L)).thenReturn(Optional.of(projection));

        service.updateStatus(
                3L, new UpdateUserRequest(UserStatus.ACTIVE, null), "admin@example.com");

        assertEquals(UserStatus.ACTIVE, user.getStatus());
        org.junit.jupiter.api.Assertions.assertNull(user.getLockReason());
        verify(userRepository).save(user);
    }

    private UserWithOrganizationProjection userProjection() {
        UserWithOrganizationProjection projection = mock(UserWithOrganizationProjection.class);
        when(projection.getRole()).thenReturn(UserRole.WAREHOUSE_STAFF.name());
        when(projection.getStatus()).thenReturn(UserStatus.ACTIVE.name());
        when(projection.getLoginMethod()).thenReturn("EMAIL");
        return projection;
    }
}
