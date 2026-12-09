package com.warehouse.inbound.service;

import com.warehouse.common.enums.InboundStatus;
import com.warehouse.common.enums.InboundTimeSlot;
import com.warehouse.common.enums.UserRole;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.common.response.PageResponse;
import com.warehouse.common.util.EnumParser;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import com.warehouse.inbound.dto.CancelInboundReceiptRequest;
import com.warehouse.inbound.dto.CreateInboundReceiptRequest;
import com.warehouse.inbound.dto.InboundCountingRequest;
import com.warehouse.inbound.dto.InboundDiscrepancyReportResponse;
import com.warehouse.inbound.dto.InboundItemRequest;
import com.warehouse.inbound.dto.InboundReceiptDetailResponse;
import com.warehouse.inbound.dto.InboundReceiptItemResponse;
import com.warehouse.inbound.dto.InboundReceiptResponse;
import com.warehouse.inbound.dto.InboundScanRequest;
import com.warehouse.inbound.dto.InboundStatusCountsResponse;
import com.warehouse.inbound.dto.StartInboundReceiptRequest;
import com.warehouse.inbound.dto.UpdateInboundActualQuantityRequest;
import com.warehouse.inbound.dto.UpdateInboundItemRequest;
import com.warehouse.inbound.dto.UpdateInboundReceiptRequest;
import com.warehouse.inbound.model.InboundReceipt;
import com.warehouse.inbound.model.InboundReceiptItem;
import com.warehouse.inbound.repository.InboundReceiptItemProjection;
import com.warehouse.inbound.repository.InboundReceiptItemRepository;
import com.warehouse.inbound.repository.InboundReceiptRepository;
import com.warehouse.inbound.repository.InboundReceiptSummaryProjection;
import com.warehouse.inbound.repository.InboundStatusCountsProjection;
import com.warehouse.inventory.repository.InventoryRepository;
import com.warehouse.inventory.service.InventoryMovementRecorder;
import com.warehouse.zone.service.WarehouseZoneCapacityService;
import com.warehouse.invoice.repository.InvoiceRepository;
import com.warehouse.common.enums.InvoiceStatus;
import com.warehouse.product.model.Product;
import com.warehouse.product.repository.ProductRepository;
import com.warehouse.user.model.User;
import com.warehouse.user.repository.UserRepository;
import com.warehouse.vehicle.dto.VehicleResponse;
import com.warehouse.vehicle.service.VehicleService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InboundReceiptServiceImpl implements InboundReceiptService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter RECEIPT_MONTH = DateTimeFormatter.ofPattern("yyyyMM");
    private static final Pattern LOCATION_CODE_PATTERN = Pattern.compile("^Z[A-Z]-[A-Z0-9]+(?:-[A-Z0-9]+)*$");
    private static final int MAX_PAGE_SIZE = 100;

    private final InboundReceiptRepository receiptRepository;
    private final InboundReceiptItemRepository itemRepository;
    private final CustomerRepository customerRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;
    private final InventoryRepository inventoryRepository;
    private final InventoryMovementRecorder movementRecorder;
    private final InvoiceRepository invoiceRepository;
    private final WarehouseZoneCapacityService zoneCapacityService;
    @org.springframework.beans.factory.annotation.Autowired
    private com.warehouse.customer.service.RentalBillingService rentalBillingService;
    private final VehicleService vehicleService;

    @Autowired
    public InboundReceiptServiceImpl(
            InboundReceiptRepository receiptRepository,
            InboundReceiptItemRepository itemRepository,
            CustomerRepository customerRepository,
            ProductRepository productRepository,
            UserRepository userRepository,
            InventoryRepository inventoryRepository,
            InventoryMovementRecorder movementRecorder,
            InvoiceRepository invoiceRepository,
            WarehouseZoneCapacityService zoneCapacityService,
            VehicleService vehicleService) {
        this.receiptRepository = receiptRepository;
        this.itemRepository = itemRepository;
        this.customerRepository = customerRepository;
        this.productRepository = productRepository;
        this.userRepository = userRepository;
        this.inventoryRepository = inventoryRepository;
        this.movementRecorder = movementRecorder;
        this.invoiceRepository = invoiceRepository;
        this.zoneCapacityService = zoneCapacityService;
        this.vehicleService = vehicleService;
    }

    public InboundReceiptServiceImpl(InboundReceiptRepository receiptRepository, InboundReceiptItemRepository itemRepository,
            CustomerRepository customerRepository, ProductRepository productRepository, UserRepository userRepository,
            InventoryRepository inventoryRepository, InventoryMovementRecorder movementRecorder, InvoiceRepository invoiceRepository,
            WarehouseZoneCapacityService zoneCapacityService) {
        this(receiptRepository, itemRepository, customerRepository, productRepository, userRepository, inventoryRepository,
                movementRecorder, invoiceRepository, zoneCapacityService, null);
    }

    public InboundReceiptServiceImpl(InboundReceiptRepository receiptRepository, InboundReceiptItemRepository itemRepository,
            CustomerRepository customerRepository, ProductRepository productRepository, UserRepository userRepository,
            InventoryRepository inventoryRepository, InventoryMovementRecorder movementRecorder, InvoiceRepository invoiceRepository) {
        this(receiptRepository,itemRepository,customerRepository,productRepository,userRepository,inventoryRepository,movementRecorder,invoiceRepository,null,null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InboundReceiptResponse> getReceipts(
            String email, String role, String status, LocalDate from, LocalDate to,
            Long requestedCustomerId, String keyword, String dockCode, String timeSlot, Pageable pageable) {
        validatePageable(pageable);
        validateDateRange(from, to);
        UserRole userRole = parseRole(role);
        Long customerId = userRole == UserRole.CUSTOMER
                ? getOwnCustomer(email).getId()
                : requestedCustomerId;
        if (customerId != null && !customerRepository.existsById(customerId)) {
            throw new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng");
        }
        Page<InboundReceiptSummaryProjection> page = receiptRepository.searchReceipts(
                customerId,
                EnumParser.parseFilter(status, InboundStatus.class, "status"),
                from,
                to,
                blankToNull(keyword),
                blankToNull(dockCode),
                EnumParser.parseFilter(timeSlot, InboundTimeSlot.class, "timeSlot"),
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        return PageResponse.from(page.map(InboundReceiptResponse::from));
    }

    @Override
    @Transactional(readOnly = true)
    public InboundStatusCountsResponse getStatusCounts(String email, String role, LocalDate from, LocalDate to) {
        validateDateRange(from, to);
        Long customerId = parseRole(role) == UserRole.CUSTOMER ? getOwnCustomer(email).getId() : null;
        InboundStatusCountsProjection counts = receiptRepository.getStatusCounts(customerId, from, to);
        return InboundStatusCountsResponse.from(counts);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptDetailResponse create(String email, String role, CreateInboundReceiptRequest request) {
        UserRole userRole = parseRole(role);
        Long customerId;
        if (userRole == UserRole.CUSTOMER) {
            customerId = getOwnCustomer(email).getId();
        } else if (userRole == UserRole.ADMIN) {
            if (request.customerId() == null) {
                throw badRequest("Admin phải chỉ định customerId");
            }
            customerId = request.customerId();
            if (!customerRepository.existsById(customerId)) {
                throw new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng");
            }
        } else {
            throw forbidden("Nhân viên kho không được tạo phiếu nhập");
        }

        User user = findUser(email);
        validateUniqueProducts(request.items());
        Customer customer = customerRepository.findLockedById(customerId)
                .orElseThrow(() -> new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        ensureNoOverdueDebt(customerId);
        BigDecimal requestedVolume = BigDecimal.ZERO;
        List<Product> products = new ArrayList<>();
        for (InboundItemRequest itemRequest : request.items()) {
            Product product = findOwnedProduct(itemRequest.productId(), customerId);
            ensureActiveAndSized(product);
            requestedVolume = requestedVolume.add(product.getVolumeM3().multiply(itemRequest.expectedQuantity()));
            products.add(product);
        }
        ensureCapacity(customer, requestedVolume);
        InboundReceipt receipt = new InboundReceipt();
        LocalDateTime now = now();
        receipt.setReceiptCode("NK-" + now.format(RECEIPT_MONTH) + "-" + UUID.randomUUID());
        receipt.setCustomerId(customerId);
        receipt.setCreatedBy(user.getId());
        receipt.setStatus(InboundStatus.SCHEDULED);
        receipt.setExpectedAt(request.expectedAt());
        assignVehicle(receipt, request.vehicleId(), request.vehiclePlate(), request.vehicleType());
        receipt.setDockCode(blankToNull(request.dockCode()));
        receipt.setTimeSlot(request.timeSlot());
        receipt.setNote(blankToNull(request.note()));
        receipt.setCreatedAt(now);
        receipt = receiptRepository.saveAndFlush(receipt);

        List<InboundReceiptItem> items = new ArrayList<>();
        for (int i = 0; i < request.items().size(); i++) {
            InboundItemRequest itemRequest = request.items().get(i);
            Product product = products.get(i);
            items.add(newItem(receipt.getId(), product.getId(), itemRequest.expectedQuantity(), itemRequest.note()));
        }
        itemRepository.saveAllAndFlush(items);
        return toDetail(receipt);
    }

    @Override
    @Transactional(readOnly = true)
    public InboundReceiptDetailResponse getById(Long id, String email, String role) {
        InboundReceipt receipt = getAccessibleReceipt(id, email, role);
        return toDetail(receipt);
    }

    @Override
    @Transactional
    public InboundReceiptDetailResponse update(Long id, String email, UpdateInboundReceiptRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureOwner(receipt, email);
        ensureStatus(receipt, InboundStatus.SCHEDULED);
        receipt.setExpectedAt(request.expectedAt());
        if (request.vehicleId() != null) assignVehicle(receipt, request.vehicleId(), null, null);
        else if (request.vehiclePlate() != null) {
            receipt.setVehicleId(null);
            receipt.setVehiclePlate(blankToNull(request.vehiclePlate()));
        }
        receipt.setTimeSlot(request.timeSlot());
        receipt.setNote(blankToNull(request.note()));
        receiptRepository.saveAndFlush(receipt);
        return toDetail(receipt);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptItemResponse addItem(Long id, String email, InboundItemRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureOwner(receipt, email);
        ensureStatus(receipt, InboundStatus.SCHEDULED);
        if (itemRepository.findByReceiptIdAndProductId(id, request.productId()).isPresent()) {
            throw new BusinessException(HttpStatus.CONFLICT, "DUPLICATE_RECEIPT_ITEM", "Sản phẩm đã có trong phiếu");
        }
        Customer customer = lockCustomer(receipt.getCustomerId());
        Product product = findOwnedProduct(request.productId(), receipt.getCustomerId());
        ensureActiveAndSized(product);
        ensureCapacity(
                customer,
                product.getVolumeM3().multiply(request.expectedQuantity()));
        InboundReceiptItem item = itemRepository.saveAndFlush(
                newItem(id, product.getId(), request.expectedQuantity(), request.note()));
        return findItemView(id, item.getId());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptItemResponse updateItem(
            Long id, Long itemId, String email, UpdateInboundItemRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureOwner(receipt, email);
        ensureStatus(receipt, InboundStatus.SCHEDULED);
        InboundReceiptItem item = findItem(id, itemId);
        Product product = findOwnedProduct(item.getProductId(), receipt.getCustomerId());
        ensureActiveAndSized(product);
        Customer customer = lockCustomer(receipt.getCustomerId());
        BigDecimal volumeChange = product.getVolumeM3().multiply(
                request.expectedQuantity().subtract(item.getExpectedQuantity()));
        ensureCapacity(customer, volumeChange);
        item.setExpectedQuantity(request.expectedQuantity());
        item.setNote(blankToNull(request.note()));
        itemRepository.saveAndFlush(item);
        return findItemView(id, itemId);
    }

    @Override
    @Transactional
    public void deleteItem(Long id, Long itemId, String email) {
        InboundReceipt receipt = lockReceipt(id);
        ensureOwner(receipt, email);
        ensureStatus(receipt, InboundStatus.SCHEDULED);
        InboundReceiptItem item = findItem(id, itemId);
        if (itemRepository.countByReceiptId(id) <= 1) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "RECEIPT_REQUIRES_ITEM", "Phiếu nhập phải có ít nhất một sản phẩm");
        }
        itemRepository.delete(item);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptItemResponse updateActualQuantity(
            Long id, Long itemId, UpdateInboundActualQuantityRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureReceiving(receipt);
        InboundReceiptItem item = findItem(id, itemId);
        item.setActualQuantity(request.actualQuantity());
        if (request.damagedQuantity() != null) {
            item.setDamagedQuantity(request.damagedQuantity());
        }
        validateDamagedQuantity(item);
        if (request.locationCode() != null) {
            item.setLocationCode(normalizeLocationCode(request.locationCode()));
        }
        if (request.note() != null) {
            item.setNote(blankToNull(request.note()));
        }
        assignInboundLocations(receipt.getId(), receipt.getCustomerId(), List.of(item), false);
        itemRepository.saveAndFlush(item);
        return findItemView(id, itemId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptDetailResponse saveCounting(Long id, InboundCountingRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureReceiving(receipt);
        List<InboundReceiptItem> items = itemRepository.findByReceiptIdOrderById(id);
        Set<Long> expectedIds = new HashSet<>();
        java.util.Map<Long, InboundCountingRequest.ItemCount> countsById = new java.util.HashMap<>();
        for (InboundReceiptItem item : items) {
            expectedIds.add(item.getId());
        }
        for (InboundCountingRequest.ItemCount count : request.items()) {
            if (countsById.putIfAbsent(count.itemId(), count) != null) {
                throw badRequest("Không được gửi trùng itemId trong kết quả kiểm đếm");
            }
        }
        if (!expectedIds.equals(countsById.keySet())) {
            throw badRequest("Kết quả kiểm đếm phải bao gồm chính xác toàn bộ sản phẩm trong phiếu");
        }
        for (InboundReceiptItem item : items) {
            InboundCountingRequest.ItemCount count = countsById.get(item.getId());
            item.setActualQuantity(count.actualQuantity());
            item.setDamagedQuantity(count.damagedQuantity() == null ? BigDecimal.ZERO : count.damagedQuantity());
            validateDamagedQuantity(item);
            item.setLocationCode(normalizeLocationCode(count.locationCode()));
            item.setNote(blankToNull(count.note()));
        }
        assignInboundLocations(receipt.getId(), receipt.getCustomerId(), items, false);
        itemRepository.saveAllAndFlush(items);
        return toDetail(receipt);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptItemResponse scan(Long id, InboundScanRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureReceiving(receipt);
        String barcode = request.barcode().trim();
        List<Product> products = productRepository.findAllByCustomerIdAndBarcodeIgnoreCase(
                receipt.getCustomerId(), barcode);
        if (products.isEmpty()) {
            throw new BusinessException(
                    HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm có barcode này");
        }
        if (products.size() > 1) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "BARCODE_AMBIGUOUS", "Barcode được gán cho nhiều sản phẩm");
        }
        InboundReceiptItem item = itemRepository.findByReceiptIdAndProductId(id, products.get(0).getId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "INBOUND_ITEM_NOT_FOUND", "Sản phẩm không có trong phiếu nhập"));
        BigDecimal increment = request.quantity() == null ? BigDecimal.ONE : request.quantity();
        BigDecimal current = item.getActualQuantity() == null ? BigDecimal.ZERO : item.getActualQuantity();
        item.setActualQuantity(current.add(increment));
        assignInboundLocations(receipt.getId(), receipt.getCustomerId(), List.of(item), false);
        itemRepository.saveAndFlush(item);
        return findItemView(id, item.getId());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptDetailResponse start(Long id, StartInboundReceiptRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        ensureStatus(receipt, InboundStatus.SCHEDULED);
        receipt.setStatus(InboundStatus.RECEIVING);
        if (request != null && request.vehicleId() != null) assignVehicle(receipt, request.vehicleId(), null, null);
        if (request != null && request.dockCode() != null) {
            receipt.setDockCode(blankToNull(request.dockCode()));
        }
        List<InboundReceiptItem> items = itemRepository.findByReceiptIdOrderById(id);
        assignInboundLocations(receipt.getId(), receipt.getCustomerId(), items, false);
        itemRepository.saveAllAndFlush(items);
        receiptRepository.saveAndFlush(receipt);
        return toDetail(receipt);
    }

    private void assignVehicle(InboundReceipt receipt, Long vehicleId, String legacyPlate, String legacyType) {
        if (vehicleId == null) {
            receipt.setVehicleId(null);
            receipt.setVehiclePlate(blankToNull(legacyPlate));
            receipt.setVehicleType(blankToNull(legacyType));
            return;
        }
        VehicleResponse vehicle = vehicleService.getActive(vehicleId);
        receipt.setVehicleId(vehicle.id());
        // Keep a snapshot for legacy list/report consumers while vehicle_id is the relational source.
        receipt.setVehiclePlate(vehicle.plateNumber());
        receipt.setVehicleType(vehicle.vehicleType());
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InboundReceiptDetailResponse confirm(Long id, String email) {
        InboundReceipt receipt = lockReceipt(id);
        ensureReceiving(receipt);
        lockCustomer(receipt.getCustomerId());
        List<InboundReceiptItem> items = itemRepository.findByReceiptIdOrderById(id);
        if (items.isEmpty() || items.stream().anyMatch(item -> item.getActualQuantity() == null)) {
            throw new BusinessException(
                    HttpStatus.CONFLICT,
                    "RECEIPT_NOT_FULLY_COUNTED",
                    "Cần lưu số lượng thực nhận cho tất cả sản phẩm trước khi xác nhận");
        }
        if (zoneCapacityService == null
                && items.stream().anyMatch(item -> item.getLocationCode() == null || item.getLocationCode().isBlank())) {
            throw new BusinessException(HttpStatus.CONFLICT, "RECEIPT_LOCATION_REQUIRED",
                    "Cần có vị trí lưu kho cho tất cả sản phẩm trước khi xác nhận nhập kho");
        }
        Long actorId = findUser(email).getId();
        assignInboundLocations(receipt.getId(), receipt.getCustomerId(), items, true);
        itemRepository.saveAllAndFlush(items);
        LocalDateTime receivedAt = now();
        for (InboundReceiptItem item : items) {
            validateDamagedQuantity(item);
            if (zoneCapacityService != null) {
                zoneCapacityService.ensureLocationActive(item.getLocationCode());
            }
            var beforeRow = inventoryRepository.findByCustomerIdAndProductId(receipt.getCustomerId(), item.getProductId()).orElse(null);
            BigDecimal before = beforeRow == null ? BigDecimal.ZERO : beforeRow.getQuantity();
            Product product = productRepository.findById(item.getProductId()).orElseThrow();
            Long targetZoneId = zoneCapacityService == null ? null : zoneCapacityService.resolveZoneId(item.getLocationCode(), product.getPreferredZoneId());
            if (beforeRow != null && (before.signum() > 0 || (beforeRow.getAllocatedQuantity() != null && beforeRow.getAllocatedQuantity().signum() > 0))
                    && targetZoneId != null && beforeRow.getZoneId() != null && !targetZoneId.equals(beforeRow.getZoneId()))
                throw new BusinessException(HttpStatus.CONFLICT,"SKU_ZONE_CHANGE_REQUIRES_RELOCATION","SKU đã nằm ở zone khác; điều chuyển vị trí trước khi nhập thêm");
            BigDecimal receivedQuantity = item.getActualQuantity();
            BigDecimal volumeToAdd = product.getVolumeM3().multiply(receivedQuantity);
            if (beforeRow != null && beforeRow.getZoneId() == null && targetZoneId != null)
                volumeToAdd = volumeToAdd.add(product.getVolumeM3().multiply(before));
            if (zoneCapacityService != null) zoneCapacityService.ensureCapacity(targetZoneId, volumeToAdd);
            inventoryRepository.addReceivedQuantity(
                    receipt.getCustomerId(),
                    item.getProductId(),
                    receivedQuantity,
                    item.getLocationCode(),
                    receivedAt);
            var afterRow = inventoryRepository.findByCustomerIdAndProductId(receipt.getCustomerId(), item.getProductId()).orElseThrow();
            BigDecimal after = afterRow.getQuantity();
            movementRecorder.record(receipt.getCustomerId(),item.getProductId(),afterRow.getId(),"INBOUND",
                    after.subtract(before),before,after,beforeRow==null?null:beforeRow.getLocationCode(),item.getLocationCode(),
                    "INBOUND_RECEIPT",id,actorId,"Xác nhận nhập " + receipt.getReceiptCode());
        }
        receipt.setStatus(InboundStatus.CONFIRMED);
        receipt.setReceivedAt(receivedAt);
        receipt.setConfirmedBy(actorId);
        receiptRepository.saveAndFlush(receipt);
        return toDetail(receipt);
    }

    private void assignInboundLocations(Long receiptId, Long customerId, List<InboundReceiptItem> items, boolean enforceCapacity) {
        if (zoneCapacityService == null) return;
        lockCustomer(customerId);
        Map<Long, BigDecimal> plannedVolumeByZone = new HashMap<>();

        for (InboundReceiptItem item : items) {
            Product product = productRepository.findById(item.getProductId()).orElseThrow();
            var existingInventory = inventoryRepository
                    .findByCustomerIdAndProductId(customerId, item.getProductId()).orElse(null);
            BigDecimal receivedQuantity = item.getActualQuantity() == null
                    ? BigDecimal.ZERO : item.getActualQuantity();
            BigDecimal receivedVolume = product.getVolumeM3().multiply(receivedQuantity);
            BigDecimal unzonedExistingVolume = existingInventory != null && existingInventory.getZoneId() == null
                    ? product.getVolumeM3().multiply(existingInventory.getQuantity()) : BigDecimal.ZERO;
            BigDecimal volumeToPlan = receivedVolume.add(unzonedExistingVolume);

            var state = zoneCapacityService.placementState(customerId,item.getProductId(),receiptId);
            String locationCode = item.getLocationCode();
            if (state.locked()) {
                if (locationCode != null && state.locationCode() != null && !locationCode.equalsIgnoreCase(state.locationCode()))
                    throw new BusinessException(HttpStatus.CONFLICT,"SKU_LOCATION_LOCKED","SKU đã có vị trí cố định; sử dụng chức năng điều chuyển để đổi BIN/Rack");
                locationCode = state.locationCode();
            }
            if (locationCode == null || locationCode.isBlank()) {
                if (enforceCapacity) throw new BusinessException(HttpStatus.CONFLICT,"RECEIPT_LOCATION_REQUIRED",
                        "Cần chọn vị trí BIN/Rack cho từng sản phẩm trước khi xác nhận. " + state.reason());
                item.setLocationCode(null);
                continue;
            }
            Long preferredZoneId = state.locked() && existingInventory != null && existingInventory.getZoneId() != null
                    ? existingInventory.getZoneId() : product.getPreferredZoneId();
            Long zoneId = zoneCapacityService.validatePlacement(locationCode,preferredZoneId);
            if (enforceCapacity) zoneCapacityService.ensureCapacity(zoneId,volumeToPlan,plannedVolumeByZone.get(zoneId));
            item.setLocationCode(locationCode);
            if (zoneId != null) plannedVolumeByZone.merge(zoneId, volumeToPlan, BigDecimal::add);
        }
    }

    @Override
    @Transactional
    public InboundReceiptDetailResponse cancel(
            Long id, String email, String role, CancelInboundReceiptRequest request) {
        InboundReceipt receipt = lockReceipt(id);
        UserRole userRole = parseRole(role);
        if (userRole == UserRole.CUSTOMER) {
            ensureOwner(receipt, email);
            ensureStatus(receipt, InboundStatus.SCHEDULED);
        } else if (receipt.getStatus() != InboundStatus.SCHEDULED
                && receipt.getStatus() != InboundStatus.RECEIVING) {
            throw invalidStatus();
        }
        String reason = request == null ? null : blankToNull(request.reason());
        if (userRole != UserRole.CUSTOMER && reason == null) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "REJECTION_REASON_REQUIRED", "Vui lòng nhập lý do từ chối.");
        }
        receipt.setStatus(InboundStatus.CANCELLED);
        if (reason != null) {
            String prefix = blankToNull(receipt.getNote());
            String reasonNote = (userRole == UserRole.CUSTOMER ? "Lý do hủy: " : "Lý do từ chối: ") + reason;
            receipt.setNote(prefix == null ? reasonNote : prefix + "\n" + reasonNote);
        }
        receiptRepository.saveAndFlush(receipt);
        return toDetail(receipt);
    }

    @Override
    @Transactional(readOnly = true)
    public InboundDiscrepancyReportResponse getDiscrepancyReport(Long id, String email, String role) {
        InboundReceipt receipt = getAccessibleReceipt(id, email, role);
        List<InboundDiscrepancyReportResponse.DiscrepancyItem> discrepancies = new ArrayList<>();
        BigDecimal totalShortage = BigDecimal.ZERO;
        BigDecimal totalDamaged = BigDecimal.ZERO;
        for (InboundReceiptItemProjection item : itemRepository.findItemViews(id)) {
            BigDecimal actual = item.getActualQuantity();
            BigDecimal damaged = item.getDamagedQuantity() == null ? BigDecimal.ZERO : item.getDamagedQuantity();
            if (actual == null) {
                continue;
            }
            BigDecimal variance = actual.add(damaged).subtract(item.getExpectedQuantity());
            if (variance.signum() != 0 || damaged.signum() > 0) {
                discrepancies.add(new InboundDiscrepancyReportResponse.DiscrepancyItem(
                        item.getItemId(),
                        item.getProductId(),
                        item.getSku(),
                        item.getProductName(),
                        item.getUnit(),
                        item.getExpectedQuantity(),
                        actual,
                        damaged,
                        variance,
                        item.getLocationCode(),
                        item.getNote()));
                totalShortage = totalShortage.add(
                        item.getExpectedQuantity().subtract(actual).subtract(damaged).max(BigDecimal.ZERO));
                totalDamaged = totalDamaged.add(damaged);
            }
        }
        return new InboundDiscrepancyReportResponse(
                id, receipt.getReceiptCode(), totalShortage, totalDamaged, List.copyOf(discrepancies));
    }

    private InboundReceiptDetailResponse toDetail(InboundReceipt receipt) {
        List<InboundReceiptItemResponse> items = itemRepository.findItemViews(receipt.getId()).stream()
                .map(InboundReceiptItemResponse::from)
                .toList();
        Customer customer = customerRepository.findById(receipt.getCustomerId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        String customerName = customer.getBusinessName();
        User inspector = receipt.getConfirmedBy() == null ? null
                : userRepository.findById(receipt.getConfirmedBy()).orElse(null);
        return InboundReceiptDetailResponse.from(receipt, customerName, items, inspector);
    }

    private InboundReceipt getAccessibleReceipt(Long id, String email, String role) {
        InboundReceipt receipt = receiptRepository.findById(id).orElseThrow(this::receiptNotFound);
        if (parseRole(role) == UserRole.CUSTOMER) {
            ensureOwner(receipt, email);
        }
        return receipt;
    }

    private InboundReceipt lockReceipt(Long id) {
        return receiptRepository.findByIdForUpdate(id).orElseThrow(this::receiptNotFound);
    }

    private void ensureOwner(InboundReceipt receipt, String email) {
        if (!receipt.getCustomerId().equals(getOwnCustomer(email).getId())) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN, "RECEIPT_ACCESS_DENIED", "Bạn không có quyền truy cập phiếu nhập này");
        }
    }

    private void ensureStatus(InboundReceipt receipt, InboundStatus expected) {
        if (receipt.getStatus() != expected) {
            throw invalidStatus();
        }
    }

    private void ensureReceiving(InboundReceipt receipt) {
        ensureStatus(receipt, InboundStatus.RECEIVING);
    }

    private InboundReceiptItem findItem(Long receiptId, Long itemId) {
        return itemRepository.findByIdAndReceiptId(itemId, receiptId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "INBOUND_ITEM_NOT_FOUND", "Không tìm thấy sản phẩm trong phiếu nhập"));
    }

    private InboundReceiptItemResponse findItemView(Long receiptId, Long itemId) {
        return itemRepository.findItemViews(receiptId).stream()
                .filter(item -> item.getItemId().equals(itemId))
                .findFirst()
                .map(InboundReceiptItemResponse::from)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "INBOUND_ITEM_NOT_FOUND", "Không tìm thấy sản phẩm trong phiếu nhập"));
    }

    private InboundReceiptItem newItem(Long receiptId, Long productId, BigDecimal expectedQuantity) {
        return newItem(receiptId, productId, expectedQuantity, null);
    }

    private InboundReceiptItem newItem(Long receiptId, Long productId, BigDecimal expectedQuantity, String note) {
        InboundReceiptItem item = new InboundReceiptItem();
        item.setReceiptId(receiptId);
        item.setProductId(productId);
        item.setExpectedQuantity(expectedQuantity);
        item.setNote(blankToNull(note));
        item.setDamagedQuantity(BigDecimal.ZERO);
        return item;
    }

    private Product findOwnedProduct(Long productId, Long customerId) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "Không tìm thấy sản phẩm " + productId));
        if (!product.getCustomerId().equals(customerId)) {
            throw new BusinessException(
                    HttpStatus.FORBIDDEN, "PRODUCT_ACCESS_DENIED", "Sản phẩm không thuộc khách hàng của phiếu nhập");
        }
        return product;
    }

    private Customer lockCustomer(Long customerId) {
        return customerRepository.findLockedById(customerId)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
    }

    private void ensureActiveAndSized(Product product) {
        if (product.getStatus() != com.warehouse.common.enums.ProductStatus.ACTIVE) {
            throw badRequest("Không thể tạo phiếu nhập với sản phẩm đang ẩn");
        }
        ensureSized(product);
    }

    private void ensureSized(Product product) {
        if (product.getVolumeM3() == null) {
            throw badRequest("Cần khai báo đầy đủ kích thước sản phẩm trước khi đặt lịch nhập");
        }
    }

    private void ensureCapacity(Customer customer, BigDecimal additionalVolume) {
        if (rentalBillingService != null) rentalBillingService.ensureOperational(customer.getId());
        BigDecimal usedVolume = customerRepository.sumStoredVolume(customer.getId());
        BigDecimal reservedVolume = customerRepository.sumReservedInboundVolume(customer.getId());
        if (usedVolume.add(reservedVolume).add(additionalVolume).compareTo(customer.getCapacityM3()) > 0) {
            throw new BusinessException(
                    HttpStatus.CONFLICT, "CAPACITY_EXCEEDED", "Phiếu nhập vượt quá dung tích kho đã đăng ký");
        }
    }

    private void validateDamagedQuantity(InboundReceiptItem item) {
        BigDecimal damaged = item.getDamagedQuantity() == null ? BigDecimal.ZERO : item.getDamagedQuantity();
        if (damaged.signum() < 0 || (item.getActualQuantity() != null && item.getActualQuantity().signum() < 0))
            throw badRequest("Số hàng đạt và số hàng hư hỏng không được âm");
    }

    private void validateUniqueProducts(List<InboundItemRequest> items) {
        Set<Long> productIds = new HashSet<>();
        for (InboundItemRequest item : items) {
            if (!productIds.add(item.productId())) {
                throw new BusinessException(
                        HttpStatus.BAD_REQUEST, "DUPLICATE_RECEIPT_ITEM", "Không được lặp sản phẩm trong phiếu nhập");
            }
        }
    }

    private Customer getOwnCustomer(String email) {
        User user = findUser(email);
        return customerRepository.findByUserId(user.getId())
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.NOT_FOUND,
                        "CUSTOMER_PROFILE_NOT_FOUND",
                        "Tài khoản chưa có hồ sơ khách hàng"));
    }

    private User findUser(String email) {
        return userRepository.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new BusinessException(
                        HttpStatus.UNAUTHORIZED, "UNAUTHENTICATED", "Tài khoản không còn tồn tại"));
    }

    private void ensureNoOverdueDebt(Long customerId) {
        if (invoiceRepository.existsByCustomerIdAndStatus(customerId, InvoiceStatus.OVERDUE)) {
            throw new BusinessException(
                    HttpStatus.UNPROCESSABLE_CONTENT, "OVERDUE_DEBT", "Còn hóa đơn quá hạn chưa thanh toán");
        }
    }

    private UserRole parseRole(String value) {
        try {
            return UserRole.valueOf(value);
        } catch (IllegalArgumentException | NullPointerException exception) {
            throw forbidden("Vai trò không hợp lệ");
        }
    }

    private String normalizeLocationCode(String value) {
        String locationCode = blankToNull(value);
        if (locationCode == null) {
            return null;
        }
        locationCode = locationCode.toUpperCase(Locale.ROOT);
        if (!LOCATION_CODE_PATTERN.matcher(locationCode).matches()) {
            throw badRequest("locationCode phải theo dạng ZA-R04-S02-B12");
        }
        if (zoneCapacityService != null) {
            zoneCapacityService.ensureLocationActive(locationCode);
        }
        return locationCode;
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void validateDateRange(LocalDate from, LocalDate to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw badRequest("from không được sau to");
        }
    }

    private void validatePageable(Pageable pageable) {
        if (pageable.getPageNumber() < 0 || pageable.getPageSize() < 1 || pageable.getPageSize() > MAX_PAGE_SIZE) {
            throw badRequest("page phải >= 0 và size phải từ 1 đến 100");
        }
    }

    private LocalDateTime now() {
        return LocalDateTime.now(BUSINESS_ZONE);
    }

    private BusinessException receiptNotFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "RECEIPT_NOT_FOUND", "Không tìm thấy phiếu nhập");
    }

    private BusinessException invalidStatus() {
        return new BusinessException(
                HttpStatus.CONFLICT, "INVALID_RECEIPT_STATUS", "Trạng thái phiếu nhập không cho phép thao tác này");
    }

    private BusinessException badRequest(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }

    private BusinessException forbidden(String message) {
        return new BusinessException(HttpStatus.FORBIDDEN, "FORBIDDEN", message);
    }
}
