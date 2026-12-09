package com.warehouse.user.service;

import com.warehouse.common.enums.LoginMethod;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.dto.CreateCustomerRequest;
import com.warehouse.customer.service.CustomerService;
import com.warehouse.security.PasswordPolicy;
import com.warehouse.user.dto.CreateCustomerAccountRequest;
import com.warehouse.user.dto.UserResponse;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerAccountService {
    private final UserRepository users;
    private final CustomerService customers;
    private final UserService userService;
    private final PasswordEncoder passwords;

    public CustomerAccountService(UserRepository users, CustomerService customers,
            UserService userService, PasswordEncoder passwords) {
        this.users = users;
        this.customers = customers;
        this.userService = userService;
        this.passwords = passwords;
    }

    @Transactional
    public Result create(CreateCustomerAccountRequest request) {
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        PasswordPolicy.validate(request.password());
        User existing = users.lockByEmailForVerification(email).orElse(null);
        if (existing != null && (existing.getRole() != UserRole.CUSTOMER || existing.getStatus() != UserStatus.ACTIVE)) {
            throw new BusinessException(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
                    "Email thuộc tài khoản nội bộ hoặc tài khoản đã bị khóa.");
        }
        User user = existing;
        if (user == null) {
            user = new User();
            user.setFullName(request.fullName().trim());
            user.setEmail(email);
            user.setPhone(request.phone().trim());
            user.setRole(UserRole.CUSTOMER);
            user.setLoginMethod(LoginMethod.EMAIL);
            user.setStatus(UserStatus.ACTIVE);
            user.setEmailVerified(true);
            user.setPasswordHash(passwords.encode(request.password()));
            user.setCreatedAt(LocalDateTime.now(ZoneId.of("Asia/Ho_Chi_Minh")));
            users.saveAndFlush(user);
        }
        customers.create(new CreateCustomerRequest(user.getId(), request.businessName(), request.phone(),
                request.address(), request.taxCode(), request.fullName(), email,
                request.servicePackage(), request.servicePackage().defaultCapacityM3()));
        return new Result(userService.getById(user.getId()), existing != null);
    }

    public record Result(UserResponse account, boolean accountAlreadyExisted) {}
}
