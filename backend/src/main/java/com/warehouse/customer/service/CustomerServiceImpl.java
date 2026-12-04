package com.warehouse.customer.service;

import com.warehouse.common.enums.CustomerFeeStatus;
import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.enums.UserStatus;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.common.util.DatabaseConstraintUtils;
import com.warehouse.common.util.EnumParser;
import com.warehouse.customer.dto.CreateCustomerRequest;
import com.warehouse.customer.dto.CreateMyCustomerProfileRequest;
import com.warehouse.customer.dto.CustomerListResponse;
import com.warehouse.customer.dto.CustomerResponse;
import com.warehouse.customer.dto.UpdateCustomerRequest;
import com.warehouse.customer.dto.UpdateMyCustomerRequest;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerProjection;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerServiceImpl implements CustomerService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_PAGE_SIZE = 100;

    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final ServicePlanService plans;

    public CustomerServiceImpl(CustomerRepository customerRepository, UserRepository userRepository, ServicePlanService plans) {
        this.customerRepository = customerRepository;
        this.userRepository = userRepository;
        this.plans = plans;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<CustomerListResponse> getCustomers(
            String keyword,
            String servicePackage,
            String feeStatus,
            String accountStatus,
            Pageable pageable) {
        validatePageable(pageable);
        Page<CustomerProjection> result = customerRepository.searchCustomers(
                normalizeKeyword(keyword),
                EnumParser.parseFilter(servicePackage, ServicePackage.class, "servicePackage"),
                EnumParser.parseFilter(feeStatus, CustomerFeeStatus.class, "feeStatus"),
                EnumParser.parseFilter(accountStatus, UserStatus.class, "accountStatus"),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.from(result.map(CustomerListResponse::from));
    }

    @Override
    @Transactional
    public CustomerResponse create(CreateCustomerRequest request) {
        User user = userRepository.findById(request.userId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "Không tìm thấy tài khoản " + request.userId()));
        if (user.getRole() != UserRole.CUSTOMER) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "Chỉ có thể liên kết hồ sơ với tài khoản CUSTOMER");
        }
        if (customerRepository.existsByUserId(user.getId())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "CUSTOMER_PROFILE_EXISTS", "Tài khoản đã có hồ sơ khách hàng");
        }

        Customer customer = new Customer();
        customer.setUserId(user.getId());
        customer.setCustomerCode(generateCustomerCode());
        customer.setBusinessName(request.businessName().trim());
        customer.setPhone(request.phone().trim());
        customer.setAddress(request.address().trim());
        customer.setTaxCode(blankToNull(request.taxCode()));
        customer.setLegalRepresentative(blankToNull(request.legalRepresentative()));
        customer.setBillingEmail(blankToNull(request.billingEmail()));
        customer.setServicePackage(request.servicePackage() == null
                ? ServicePackage.STANDARD
                : request.servicePackage());
        customer.setCapacityM3(customer.getServicePackage().defaultCapacityM3());
        customer.setCreatedAt(LocalDateTime.now(BUSINESS_ZONE));
        Customer saved;
        try {
            saved = customerRepository.saveAndFlush(customer);
        } catch (DataIntegrityViolationException exception) {
            if (DatabaseConstraintUtils.isUniqueConstraintViolation(exception, "user_id")) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "CUSTOMER_PROFILE_EXISTS",
                        "Tài khoản đã có hồ sơ khách hàng");
            }
            throw exception;
        }
        plans.startContract(saved);
        return findDetails(saved.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerResponse getById(Long id) {
        return findDetails(id);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public CustomerResponse update(Long id, UpdateCustomerRequest request) {
        Customer customer = customerRepository.findLockedById(id).orElseThrow(() -> customerNotFound(id));
        if (!customer.getServicePackage().equals(request.servicePackage())) {
            throw new BusinessException(HttpStatus.CONFLICT, "PACKAGE_CHANGE_REQUIRES_REVIEW",
                    "Thay đổi gói cần được duyệt riêng hoặc áp dụng khi gia hạn hợp đồng");
        }
        if (request.capacityM3().compareTo(customer.getServicePackage().defaultCapacityM3()) != 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "PACKAGE_CAPACITY_FIXED",
                    "Dung tích được xác định theo gói dịch vụ và không nhập tùy ý");
        }
        BigDecimal usedVolume = customerRepository.sumStoredVolume(id);
        BigDecimal reservedVolume = customerRepository.sumReservedInboundVolume(id);
        if (usedVolume.add(reservedVolume).compareTo(request.capacityM3()) > 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "CAPACITY_EXCEEDED",
                    "Không thể giảm dung tích xuống thấp hơn lượng hàng đã lưu trữ và đặt chỗ");
        }
        applyCommonFields(
                customer,
                request.businessName(),
                request.phone(),
                request.address(),
                request.legalRepresentative(),
                request.billingEmail(),
                request.bankName(),
                request.bankAccountNumber(),
                request.bankAccountHolder());
        customer.setTaxCode(blankToNull(request.taxCode()));
        customer.setCapacityM3(customer.getServicePackage().defaultCapacityM3());
        customerRepository.save(customer);
        plans.updateContract(customer);
        return findDetails(id);
    }

    @Override
    @Transactional(readOnly = true)
    public CustomerResponse getMe(String email) {
        return customerRepository.findCustomerDetailsByUserEmail(email)
                .map(CustomerResponse::from)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "CUSTOMER_PROFILE_NOT_FOUND", "Tài khoản chưa có hồ sơ khách hàng"));
    }

    @Override
    @Transactional
    public CustomerResponse createMe(String email, CreateMyCustomerProfileRequest request) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Tài khoản không còn tồn tại"));
        if (user.getRole() != UserRole.CUSTOMER) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN, "CUSTOMER_ROLE_REQUIRED", "Chỉ tài khoản Customer mới được tạo hồ sơ doanh nghiệp");
        }
        if (customerRepository.existsByUserId(user.getId())) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "CUSTOMER_PROFILE_EXISTS", "Tài khoản đã có hồ sơ khách hàng");
        }

        Customer customer = new Customer();
        customer.setUserId(user.getId());
        customer.setCustomerCode(generateCustomerCode());
        customer.setBusinessName(request.businessName().trim());
        customer.setPhone(request.phone().trim());
        customer.setAddress(request.address().trim());
        customer.setTaxCode(blankToNull(request.taxCode()));
        customer.setLegalRepresentative(blankToNull(request.legalRepresentative()));
        customer.setBillingEmail(blankToNull(request.billingEmail()));
        customer.setBankName(blankToNull(request.bankName()));
        customer.setBankAccountNumber(blankToNull(request.bankAccountNumber()));
        customer.setBankAccountHolder(blankToNull(request.bankAccountHolder()));
        // Capacity is assigned by the server from the selected package.
        customer.setServicePackage(request.servicePackage() == null ? ServicePackage.STANDARD : request.servicePackage());
        customer.setCapacityM3(customer.getServicePackage().defaultCapacityM3());
        customer.setCreatedAt(LocalDateTime.now(BUSINESS_ZONE));
        try {
            Customer saved = customerRepository.saveAndFlush(customer);
            plans.startContract(saved);
            return findDetails(saved.getId());
        } catch (DataIntegrityViolationException exception) {
            if (DatabaseConstraintUtils.isUniqueConstraintViolation(exception, "user_id")) {
                throw new BusinessException(
                        HttpStatus.CONFLICT, "CUSTOMER_PROFILE_EXISTS", "Tài khoản đã có hồ sơ khách hàng");
            }
            throw exception;
        }
    }

    @Override
    @Transactional
    public CustomerResponse updateMe(String email, UpdateMyCustomerRequest request) {
        Customer customer = customerRepository.findByUserId(findCurrentCustomerUserId(email))
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "CUSTOMER_PROFILE_NOT_FOUND", "Tài khoản chưa có hồ sơ khách hàng"));
        applyCommonFields(
                customer,
                request.businessName(),
                request.phone(),
                request.address(),
                request.legalRepresentative(),
                request.billingEmail(),
                request.bankName(),
                request.bankAccountNumber(),
                request.bankAccountHolder());
        customerRepository.save(customer);
        return findDetails(customer.getId());
    }

    private Long findCurrentCustomerUserId(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .map(user -> user.getId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Tài khoản không còn tồn tại"));
    }

    private CustomerResponse findDetails(Long id) {
        return customerRepository.findCustomerDetailsById(id)
                .map(CustomerResponse::from)
                .orElseThrow(() -> customerNotFound(id));
    }

    private void applyCommonFields(
            Customer customer,
            String businessName,
            String phone,
            String address,
            String legalRepresentative,
            String billingEmail,
            String bankName,
            String bankAccountNumber,
            String bankAccountHolder) {
        customer.setBusinessName(businessName.trim());
        customer.setPhone(phone.trim());
        customer.setAddress(address.trim());
        customer.setLegalRepresentative(blankToNull(legalRepresentative));
        customer.setBillingEmail(blankToNull(billingEmail));
        customer.setBankName(blankToNull(bankName));
        customer.setBankAccountNumber(blankToNull(bankAccountNumber));
        customer.setBankAccountHolder(blankToNull(bankAccountHolder));
    }

    private String generateCustomerCode() {
        return "CUST-VN" + UUID.randomUUID().toString()
                .replace("-", "")
                .substring(0, 8)
                .toUpperCase(Locale.ROOT);
    }

    private String normalizeKeyword(String keyword) {
        return keyword == null || keyword.isBlank() ? null : keyword.trim();
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void validatePageable(Pageable pageable) {
        if (pageable.getPageNumber() < 0 || pageable.getPageSize() < 1 || pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "page phải >= 0 và size phải từ 1 đến 100");
        }
    }

    private BusinessException customerNotFound(Long id) {
        return new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng " + id);
    }
}
