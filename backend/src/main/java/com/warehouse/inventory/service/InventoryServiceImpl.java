package com.warehouse.inventory.service;

import com.warehouse.common.enums.StockStatus;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.common.util.EnumParser;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inventory.dto.InventoryAdminSummaryResponse;
import com.warehouse.inventory.dto.InventoryCustomerSummaryResponse;
import com.warehouse.inventory.dto.InventoryCustomerResponse;
import com.warehouse.inventory.dto.InventoryDetailResponse;
import com.warehouse.inventory.dto.InventoryResponse;
import com.warehouse.inventory.dto.UpdateInventoryLocationRequest;
import com.warehouse.inventory.model.Inventory;
import com.warehouse.inventory.repository.InventoryDetailProjection;
import com.warehouse.inventory.repository.InventoryProjection;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.repository.InventorySummaryProjection;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.math.BigDecimal;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.beans.factory.annotation.Autowired;

@Service
public class InventoryServiceImpl implements InventoryService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern LOCATION_CODE_PATTERN = Pattern.compile("^Z[A-Z0-9]+(?:-[A-Z0-9]+)*$");

    private final InventoryRepository inventoryRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryMovementRecorder movementRecorder;
    private final JdbcTemplate jdbc;

    @Autowired
    public InventoryServiceImpl(
            InventoryRepository inventoryRepository,
            CustomerRepository customerRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            InventoryMovementRecorder movementRecorder,
            JdbcTemplate jdbc) {
        this.inventoryRepository = inventoryRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.movementRecorder = movementRecorder;
        this.jdbc = jdbc;
    }

    public InventoryServiceImpl(InventoryRepository inventoryRepository, CustomerRepository customerRepository,
            ProductRepository productRepository, UserRepository userRepository) {
        this(inventoryRepository, customerRepository, productRepository, userRepository, null, null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InventoryResponse> getInventory(
            String keyword,
            Long customerId,
            String stockStatus,
            String zone,
            Pageable pageable) {
        validatePageable(pageable);
        Page<InventoryProjection> result = inventoryRepository.searchInventory(
                customerId,
                blankToNull(keyword),
                EnumParser.parseFilter(stockStatus, StockStatus.class, "stockStatus"),
                normalizeZone(zone),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.from(result.map(InventoryResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryAdminSummaryResponse getAdminSummary(Long customerId) {
        if (customerId != null && !customerRepository.existsById(customerId)) {
            throw customerNotFound(customerId);
        }
        InventorySummaryProjection summary = inventoryRepository.getAdminSummary(customerId);
        return InventoryAdminSummaryResponse.from(summary);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InventoryCustomerResponse> getMyInventory(
            String email,
            String keyword,
            String stockStatus,
            Pageable pageable) {
        validatePageable(pageable);
        Long customerId = getOwnCustomer(email).getId();
        Page<InventoryProjection> result = inventoryRepository.searchInventory(
                customerId,
                blankToNull(keyword),
                EnumParser.parseFilter(stockStatus, StockStatus.class, "stockStatus"),
                null,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.from(result.map(InventoryCustomerResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryCustomerSummaryResponse getMySummary(String email) {
        Customer customer = getOwnCustomer(email);
        return InventoryCustomerSummaryResponse.from(
                inventoryRepository.getCustomerSummary(customer.getId()),
                customer.getCapacityM3());
    }

    @Override
    @Transactional(readOnly = true)
    public InventoryDetailResponse getProductInventory(Long productId, String email, String role) {
        UserRole userRole = parseRole(role);
        Long customerId = userRole == UserRole.CUSTOMER ? getOwnCustomer(email).getId() : null;
        InventoryDetailProjection result = inventoryRepository
                .findDetailByProductId(productId, customerId)
                .orElse(null);
        if (result != null) {
            return InventoryDetailResponse.from(result);
        }
        var product = productRepository.findProductViewById(productId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm " + productId));
        if (customerId != null && !customerId.equals(product.getCustomerId())) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN,
                    "PRODUCT_ACCESS_DENIED",
                    "Bạn không có quyền truy cập tồn kho sản phẩm này");
        }
        return InventoryDetailResponse.empty(productId, product.getName());
    }

    @Override
    @Transactional
    public InventoryResponse updateLocation(Long inventoryId, UpdateInventoryLocationRequest request) {
        return updateLocation(inventoryId, request, null);
    }

    @Override
    @Transactional
    public InventoryResponse updateLocation(Long inventoryId, UpdateInventoryLocationRequest request, String actorEmail) {
        Inventory inventory = inventoryRepository.findById(inventoryId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "INVENTORY_NOT_FOUND", "Không tìm thấy bản ghi tồn kho " + inventoryId));
        String locationCode = request.locationCode().trim().toUpperCase(Locale.ROOT);
        if (!LOCATION_CODE_PATTERN.matcher(locationCode).matches()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "locationCode phải theo dạng ZA-R04-S02-B12");
        }
        Long oldZoneId = inventory.getZoneId();
        String oldLocation = inventory.getLocationCode();
        Long newZoneId = request.zoneId();
        if (newZoneId == null) {
            String zoneCode = locationCode.substring(1).split("-", 2)[0];
            var matchingZones = jdbc.queryForList("SELECT id FROM warehouse_zones WHERE zone_code=?", zoneCode);
            if (matchingZones.isEmpty()) throw new BusinessException(HttpStatus.CONFLICT, "ZONE_NOT_FOUND", "Hãy chọn zone đã được cấu hình trước khi đổi vị trí");
            newZoneId = ((Number) matchingZones.get(0).get("id")).longValue();
        }
        if (newZoneId != null) {
            var zones = jdbc.queryForList("SELECT id,zone_code,status,capacity_m3 FROM warehouse_zones WHERE id=? FOR UPDATE", newZoneId);
            if (zones.isEmpty()) throw new BusinessException(HttpStatus.NOT_FOUND, "ZONE_NOT_FOUND", "Không tìm thấy zone đích");
            var zone = zones.get(0);
            if (!locationCode.substring(1, 2).equals(zone.get("zone_code")))
                throw new BusinessException(HttpStatus.BAD_REQUEST, "ZONE_LOCATION_MISMATCH", "Mã zone trong vị trí phải trùng với zone đã chọn");
            if (!"ACTIVE".equals(zone.get("status"))) throw new BusinessException(HttpStatus.CONFLICT, "ZONE_INACTIVE", "Zone đích không hoạt động");
            Integer locationCount = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM warehouse_locations
                    WHERE location_code=? AND zone_id=? AND status='ACTIVE'
                    """, Integer.class, locationCode, newZoneId);
            if (locationCount == null || locationCount == 0)
                throw new BusinessException(HttpStatus.BAD_REQUEST, "WAREHOUSE_LOCATION_UNAVAILABLE",
                        "Vị trí BIN/Rack không tồn tại hoặc đã ngừng sử dụng");
            BigDecimal addVolume = jdbc.queryForObject("SELECT quantity*COALESCE(volume_m3,0) FROM inventory JOIN products ON products.id=inventory.product_id WHERE inventory.id=?", BigDecimal.class, inventoryId);
            BigDecimal used = jdbc.queryForObject("SELECT COALESCE(SUM(i.quantity*p.volume_m3),0) FROM inventory i JOIN products p ON p.id=i.product_id WHERE i.zone_id=?", BigDecimal.class, newZoneId);
            if (!newZoneId.equals(oldZoneId) && used.add(addVolume == null ? BigDecimal.ZERO : addVolume).compareTo((BigDecimal) zone.get("capacity_m3")) > 0)
                throw new BusinessException(HttpStatus.CONFLICT, "ZONE_CAPACITY_EXCEEDED", "Zone đích không đủ sức chứa");
            inventory.setZoneId(newZoneId);
        }
        inventory.setLocationCode(locationCode);
        inventory.setUpdatedAt(LocalDateTime.now(BUSINESS_ZONE));
        inventoryRepository.save(inventory);
        if (!java.util.Objects.equals(oldZoneId, inventory.getZoneId()) || !java.util.Objects.equals(oldLocation, locationCode)) {
            BigDecimal quantity = inventory.getQuantity();
            Long actorId = actorEmail == null ? null : userRepository.findByEmailIgnoreCase(actorEmail).map(User::getId).orElse(null);
            movementRecorder.record(inventory.getCustomerId(), inventory.getProductId(), inventory.getId(), "RELOCATE",
                    BigDecimal.ZERO, quantity, quantity, oldLocation, locationCode, "INVENTORY", inventoryId, actorId,
                    request.reason());
        }
        return inventoryRepository.findInventoryViewById(inventoryId)
                .map(InventoryResponse::from)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "INVENTORY_NOT_FOUND", "Không tìm thấy bản ghi tồn kho " + inventoryId));
    }

    private Customer getOwnCustomer(String email) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Tài khoản không còn tồn tại"));
        return customerRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "CUSTOMER_PROFILE_NOT_FOUND", "Tài khoản chưa có hồ sơ khách hàng"));
    }

    private String normalizeZone(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String zone = value.trim().toUpperCase(Locale.ROOT);
        if (!zone.matches("[A-Z]")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "zone phải là một ký tự A-Z");
        }
        return zone;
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

    private UserRole parseRole(String role) {
        try {
            return UserRole.valueOf(role);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Vai trò không hợp lệ");
        }
    }

    private BusinessException customerNotFound(Long id) {
        return new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng " + id);
    }
}
