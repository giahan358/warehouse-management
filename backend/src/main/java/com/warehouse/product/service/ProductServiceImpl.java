package com.warehouse.product.service;

import com.warehouse.common.enums.ProductCategory;
import com.warehouse.common.enums.ProductStatus;
import com.warehouse.common.enums.StockStatus;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.common.util.DatabaseConstraintUtils;
import com.warehouse.common.util.EnumParser;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.product.dto.ProductRequest;
import com.warehouse.product.dto.ProductResponse;
import com.warehouse.product.dto.UpdateProductStatusRequest;
import com.warehouse.product.dto.UpdateProductRequest;
import com.warehouse.product.model.Product;
import com.warehouse.product.repository.ProductProjection;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

@Service
public class ProductServiceImpl implements ProductService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final BigDecimal CUBIC_CENTIMETERS_PER_CUBIC_METER = BigDecimal.valueOf(1_000_000);
    private static final int MAX_PAGE_SIZE = 100;

    private final ProductRepository productRepository;
    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final JdbcTemplate jdbc;

    @Autowired
    public ProductServiceImpl(
            ProductRepository productRepository,
            CustomerRepository customerRepository,
            UserRepository userRepository,
            JdbcTemplate jdbc) {
        this.productRepository = productRepository;
        this.customerRepository = customerRepository;
        this.userRepository = userRepository;
        this.jdbc = jdbc;
    }

    public ProductServiceImpl(ProductRepository productRepository,CustomerRepository customerRepository,UserRepository userRepository){this(productRepository,customerRepository,userRepository,null);}

    @Override
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> getProducts(
            String email,
            String role,
            String keyword,
            Long requestedCustomerId,
            String category,
            String status,
            String stockStatus,
            Pageable pageable) {
        validatePageable(pageable);
        UserRole userRole = parseRole(role);
        Long effectiveCustomerId = switch (userRole) {
            case CUSTOMER -> getOwnCustomer(email).getId();
            case ADMIN, WAREHOUSE_STAFF -> requestedCustomerId;
        };
        Page<ProductProjection> products = productRepository.searchProducts(
                effectiveCustomerId,
                blankToNull(keyword),
                EnumParser.parseFilter(category, ProductCategory.class, "category"),
                EnumParser.parseFilter(status, ProductStatus.class, "status"),
                EnumParser.parseFilter(stockStatus, StockStatus.class, "stockStatus"),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.from(products.map(ProductResponse::from));
    }

    @Override
    @Transactional
    public ProductResponse create(String email, String role, ProductRequest request) {
        UserRole userRole = parseRole(role);
        Long ownerCustomerId;
        if (userRole == UserRole.CUSTOMER) {
            ownerCustomerId = getOwnCustomer(email).getId();
        } else if (userRole == UserRole.ADMIN) {
            if (request.customerId() == null) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Admin phải chỉ định customerId");
            }
            if (!customerRepository.existsById(request.customerId())) {
                throw customerNotFound(request.customerId());
            }
            ownerCustomerId = request.customerId();
        } else {
            throw forbidden("Nhân viên kho không được tạo sản phẩm");
        }

        validateDimensions(request.lengthCm(), request.widthCm(), request.heightCm());
        ProductUnits.validate(request.unit());
        String sku = blankToNull(request.sku());
        if (sku == null) {
            sku = "SKU-" + ownerCustomerId + "-" + UUID.randomUUID().toString().replace("-", "").toUpperCase(Locale.ROOT);
        }
        ensureSkuAvailable(ownerCustomerId, sku, null);
        Product product = new Product();
        product.setCustomerId(ownerCustomerId);
        applyProductFields(product, request);
        product.setSku(sku);
        product.setStatus(ProductStatus.ACTIVE);
        product.setCreatedAt(LocalDateTime.now(BUSINESS_ZONE));
        return saveAndRead(product);
    }

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getById(Long id, String email, String role) {
        ProductProjection product = findProductView(id);
        if (parseRole(role) == UserRole.CUSTOMER) {
            ensureOwnership(product.getCustomerId(), email);
        }
        return ProductResponse.from(product);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ProductResponse update(Long id, String email, String role, UpdateProductRequest request) {
        ProductProjection current = findProductView(id);
        ensureCanManage(current.getCustomerId(), email, role);
        Customer customer = customerRepository.findLockedById(current.getCustomerId())
                .orElseThrow(() -> customerNotFound(current.getCustomerId()));
        Product product = productRepository.findLockedById(id).orElseThrow(() -> productNotFound(id));
        validateDimensions(request.lengthCm(), request.widthCm(), request.heightCm());
        boolean dimensionsChanged = !sameDimension(product.getLengthCm(), request.lengthCm())
                || !sameDimension(product.getWidthCm(), request.widthCm())
                || !sameDimension(product.getHeightCm(), request.heightCm());
        if (dimensionsChanged && productRepository.countActiveOperations(id) > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "PRODUCT_DIMENSIONS_LOCKED",
                    "Không thể sửa kích thước khi sản phẩm còn tồn, giữ chỗ hoặc có phiếu nhập/xuất đang xử lý");
        }
        ProductUnits.validate(request.unit());
        ensureSkuAvailable(product.getCustomerId(), request.sku(), id);
        ensureCapacityForVolumeChange(customer, product, request);
        applyProductFields(product, request);
        return saveAndRead(product);
    }

    @Override
    @Transactional
    public ProductResponse updateStatus(
            Long id,
            String email,
            String role,
            UpdateProductStatusRequest request) {
        Product product = productRepository.findById(id).orElseThrow(() -> productNotFound(id));
        ensureCanManage(product.getCustomerId(), email, role);
        if (request.status() == ProductStatus.HIDDEN
                && product.getStatus() != ProductStatus.HIDDEN
                && productRepository.countActiveOperations(id) > 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "PRODUCT_IN_ACTIVE_OPERATION",
                    "Không thể ẩn sản phẩm đang có tồn/giữ chỗ hoặc nằm trong phiếu nhập, xuất đang xử lý");
        }
        product.setStatus(request.status());
        return saveAndRead(product);
    }

    private ProductResponse saveAndRead(Product product) {
        Product saved;
        try {
            saved = productRepository.saveAndFlush(product);
        } catch (DataIntegrityViolationException exception) {
            if (DatabaseConstraintUtils.isUniqueConstraintViolation(exception, "products_index_0")) {
                throw new BusinessException(
                        HttpStatus.CONFLICT,
                        "PRODUCT_SKU_ALREADY_EXISTS",
                        "SKU đã tồn tại trong danh mục của khách hàng này");
            }
            throw exception;
        }
        return ProductResponse.from(findProductView(saved.getId()));
    }

    private void applyProductFields(Product product, ProductRequest request) {
        product.setBarcode(blankToNull(request.barcode()));
        product.setName(request.name().trim());
        product.setCategory(request.category());
        product.setDescription(blankToNull(request.description()));
        product.setUnit(request.unit().trim().toLowerCase(Locale.ROOT));
        product.setLengthCm(request.lengthCm());
        product.setWidthCm(request.widthCm());
        product.setHeightCm(request.heightCm());
        product.setVolumeM3(calculateVolume(request.lengthCm(), request.widthCm(), request.heightCm()));
        applyExtendedFields(product, request.weightKg(), request.unitsPerPallet(), request.palletTiers(),
                request.masterCartonDescription(), request.preferredZoneId(), request.trackExpiry(),
                request.expiryWarningDays(), request.fragile(), request.minStockQuantity(), request.maxStockQuantity());
    }

    private void applyProductFields(Product product, UpdateProductRequest request) {
        product.setSku(request.sku().trim());
        product.setBarcode(blankToNull(request.barcode()));
        product.setName(request.name().trim());
        product.setCategory(request.category());
        product.setDescription(blankToNull(request.description()));
        product.setUnit(request.unit().trim().toLowerCase(Locale.ROOT));
        product.setLengthCm(request.lengthCm());
        product.setWidthCm(request.widthCm());
        product.setHeightCm(request.heightCm());
        product.setVolumeM3(calculateVolume(request.lengthCm(), request.widthCm(), request.heightCm()));
        applyExtendedFields(product, request.weightKg(), request.unitsPerPallet(), request.palletTiers(),
                request.masterCartonDescription(), request.preferredZoneId(), request.trackExpiry(),
                request.expiryWarningDays(), request.fragile(), request.minStockQuantity(), request.maxStockQuantity());
    }

    private void applyExtendedFields(Product product, BigDecimal weightKg, Integer unitsPerPallet, Short palletTiers,
            String cartonDescription, Long preferredZoneId, Boolean trackExpiry, Short expiryWarningDays,
            Boolean fragile, BigDecimal minStock, BigDecimal maxStock) {
        if (minStock != null && maxStock != null && minStock.compareTo(maxStock) > 0) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_STOCK_THRESHOLDS",
                    "minStockQuantity không được lớn hơn maxStockQuantity");
        }
        boolean tracksExpiry = Boolean.TRUE.equals(trackExpiry);
        if (tracksExpiry && expiryWarningDays == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_EXPIRY_WARNING",
                    "Cần khai báo expiryWarningDays khi SKU theo dõi hạn dùng");
        }
        if (preferredZoneId != null && jdbc != null) {
            Integer active = jdbc.queryForObject("SELECT COUNT(*) FROM warehouse_zones WHERE id=? AND status='ACTIVE'", Integer.class, preferredZoneId);
            if (active == null || active == 0) throw new BusinessException(HttpStatus.BAD_REQUEST,"INVALID_PREFERRED_ZONE","Zone phù hợp không tồn tại hoặc đang ngừng hoạt động");
            Integer categoryAllowed = jdbc.queryForObject("SELECT COUNT(*) FROM warehouse_zone_categories WHERE zone_id=?",Integer.class,preferredZoneId);
            if (categoryAllowed != null && categoryAllowed > 0) {
                Integer match = jdbc.queryForObject("SELECT COUNT(*) FROM warehouse_zone_categories WHERE zone_id=? AND category=?",Integer.class,preferredZoneId,productCategoryValue(product));
                if (match == null || match == 0) throw new BusinessException(HttpStatus.BAD_REQUEST,"ZONE_CATEGORY_NOT_ALLOWED","Zone không hỗ trợ danh mục sản phẩm này");
            }
        }
        product.setWeightKg(weightKg);
        product.setUnitsPerPallet(unitsPerPallet);
        product.setPalletTiers(palletTiers);
        product.setMasterCartonDescription(blankToNull(cartonDescription));
        product.setPreferredZoneId(preferredZoneId);
        product.setTrackExpiry(tracksExpiry);
        product.setExpiryWarningDays(tracksExpiry ? expiryWarningDays : null);
        product.setFragile(Boolean.TRUE.equals(fragile));
        product.setMinStockQuantity(minStock);
        product.setMaxStockQuantity(maxStock);
    }

    private String productCategoryValue(Product product){return product.getCategory()==null?null:product.getCategory().name();}

    private BigDecimal calculateVolume(BigDecimal length, BigDecimal width, BigDecimal height) {
        if (length == null) {
            return null;
        }
        return length.multiply(width).multiply(height)
                .divide(CUBIC_CENTIMETERS_PER_CUBIC_METER, 6, RoundingMode.HALF_UP);
    }

    private void validateDimensions(BigDecimal length, BigDecimal width, BigDecimal height) {
        int presentCount = (length == null ? 0 : 1) + (width == null ? 0 : 1) + (height == null ? 0 : 1);
        if (presentCount != 0 && presentCount != 3) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "VALIDATION_ERROR",
                    "lengthCm, widthCm và heightCm phải được cung cấp cùng nhau");
        }
    }

    private void ensureSkuAvailable(Long customerId, String sku, Long excludedProductId) {
        boolean exists = excludedProductId == null
                ? productRepository.existsByCustomerIdAndSkuIgnoreCase(customerId, sku.trim())
                : productRepository.existsByCustomerIdAndSkuIgnoreCaseAndIdNot(
                        customerId, sku.trim(), excludedProductId);
        if (exists) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "PRODUCT_SKU_ALREADY_EXISTS", "SKU đã tồn tại trong danh mục khách hàng");
        }
    }

    private boolean sameDimension(BigDecimal current, BigDecimal requested) {
        return current == null ? requested == null : requested != null && current.compareTo(requested) == 0;
    }

    private void ensureCapacityForVolumeChange(Customer customer, Product product, UpdateProductRequest request) {
        BigDecimal oldVolume = product.getVolumeM3() == null ? BigDecimal.ZERO : product.getVolumeM3();
        BigDecimal newVolume = calculateVolume(request.lengthCm(), request.widthCm(), request.heightCm());
        BigDecimal productQuantity = customerRepository.sumStoredQuantityByProduct(
                        customer.getId(), product.getId())
                .add(customerRepository.sumReservedQuantityByProduct(customer.getId(), product.getId()));
        BigDecimal volumeChange = newVolume.subtract(oldVolume).multiply(productQuantity);
        BigDecimal totalVolume = customerRepository.sumStoredVolume(customer.getId())
                .add(customerRepository.sumReservedInboundVolume(customer.getId()))
                .add(volumeChange);
        if (totalVolume.compareTo(customer.getCapacityM3()) > 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "CAPACITY_EXCEEDED",
                    "Thay đổi kích thước sản phẩm làm vượt quá dung tích kho đã đăng ký");
        }
    }

    private ProductProjection findProductView(Long id) {
        return productRepository.findProductViewById(id).orElseThrow(() -> productNotFound(id));
    }

    private Customer getOwnCustomer(String email) {
        User user = userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Tài khoản không còn tồn tại"));
        return customerRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "CUSTOMER_PROFILE_NOT_FOUND",
                        "Tài khoản chưa có hồ sơ khách hàng"));
    }

    private void ensureCanManage(Long customerId, String email, String role) {
        UserRole userRole = parseRole(role);
        if (userRole == UserRole.ADMIN) {
            return;
        }
        if (userRole == UserRole.CUSTOMER) {
            ensureOwnership(customerId, email);
            return;
        }
        throw forbidden("Nhân viên kho không được sửa thông tin sản phẩm");
    }

    private void ensureOwnership(Long productCustomerId, String email) {
        Long ownCustomerId = getOwnCustomer(email).getId();
        if (!ownCustomerId.equals(productCustomerId)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN, "PRODUCT_ACCESS_DENIED", "Bạn không có quyền truy cập sản phẩm này");
        }
    }

    private UserRole parseRole(String role) {
        try {
            return UserRole.valueOf(role);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Vai trò không hợp lệ");
        }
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

    private BusinessException productNotFound(Long id) {
        return new BusinessException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm " + id);
    }

    private BusinessException customerNotFound(Long id) {
        return new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng " + id);
    }

    private BusinessException forbidden(String message) {
        return new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
