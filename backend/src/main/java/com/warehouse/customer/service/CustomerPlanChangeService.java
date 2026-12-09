package com.warehouse.customer.service;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.repository.CustomerRepository;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerPlanChangeService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate jdbc;
    private final CustomerRepository customers;

    public CustomerPlanChangeService(JdbcTemplate jdbc, CustomerRepository customers) {
        this.jdbc = jdbc;
        this.customers = customers;
    }

    @Transactional
    public Map<String, Object> requestUpgrade(String email, ServicePackage requestedPackage) {
        var customer = customers.findCustomerDetailsByUserEmail(email).orElseThrow(() ->
                new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_PROFILE_NOT_FOUND", "Chưa có hồ sơ khách hàng"));
        jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE", Long.class, customer.getId());
        Integer prepaid=jdbc.queryForObject("SELECT COUNT(*) FROM customer_contracts WHERE customer_id=? AND billing_mode='PREPAID'",Integer.class,customer.getId());
        if(prepaid!=null && prepaid>0) throw badRequest("Hợp đồng trả trước giữ gói và giá đã xác nhận; hãy chọn gói mới khi gia hạn.");
        if (requestedPackage.defaultCapacityM3().compareTo(customer.getCapacityM3()) <= 0) {
            throw badRequest("Trong thời hạn hợp đồng chỉ được gửi yêu cầu nâng lên gói có dung tích cao hơn");
        }
        Integer existing = jdbc.queryForObject("""
                SELECT COUNT(*) FROM customer_plan_change_requests
                WHERE customer_id=? AND status IN ('PENDING','APPROVED')
                """, Integer.class, customer.getId());
        if (existing != null && existing > 0) {
            throw new BusinessException(HttpStatus.CONFLICT, "PLAN_CHANGE_ALREADY_PENDING",
                    "Khách hàng đã có yêu cầu đổi gói chưa được xử lý");
        }
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        List<Map<String, Object>> contracts = jdbc.queryForList("""
                SELECT id,end_date FROM customer_contracts
                WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=?
                ORDER BY start_date DESC,id DESC LIMIT 1
                """, customer.getId(), today, today);
        if (contracts.isEmpty()) {
            throw new BusinessException(HttpStatus.CONFLICT, "ACTIVE_CONTRACT_REQUIRED",
                    "Chỉ có thể yêu cầu nâng gói khi hợp đồng đang có hiệu lực");
        }
        LocalDate effectiveDate = today.plusMonths(1).withDayOfMonth(1);
        LocalDate contractEnd = asDate(contracts.getFirst().get("end_date"));
        if (effectiveDate.isAfter(contractEnd)) {
            throw new BusinessException(HttpStatus.CONFLICT, "UPGRADE_REQUIRES_RENEWAL",
                    "Thời gian hiệu lực của gói mới vượt quá hợp đồng hiện tại; hãy chọn gói khi gia hạn");
        }
        jdbc.update("""
                INSERT INTO customer_plan_change_requests(customer_id,requested_package,previous_package,status,requested_by,requested_at)
                VALUES(?,?,?,'PENDING',(SELECT id FROM users WHERE LOWER(email)=LOWER(?)),?)
                """, customer.getId(), requestedPackage.name(), customer.getServicePackage(), email, LocalDateTime.now(BUSINESS_ZONE));
        Long id = jdbc.queryForObject("SELECT LAST_INSERT_ID()", Long.class);
        return jdbc.queryForMap("""
                SELECT r.id,r.customer_id AS customerId,c.business_name AS customerName,
                    c.service_package AS currentPackage,r.requested_package AS requestedPackage,
                    r.status,r.requested_at AS requestedAt,r.effective_date AS effectiveDate
                FROM customer_plan_change_requests r JOIN customers c ON c.id=r.customer_id WHERE r.id=?
                """, id);
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> mine(String email) {
        var customer = customers.findCustomerDetailsByUserEmail(email).orElseThrow(() ->
                new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_PROFILE_NOT_FOUND", "Chưa có hồ sơ khách hàng"));
        return jdbc.queryForList("""
                SELECT r.id,r.customer_id AS customerId,c.business_name AS customerName,
                    r.requested_package AS requestedPackage,r.status,r.requested_at AS requestedAt,
                    r.effective_date AS effectiveDate
                FROM customer_plan_change_requests r JOIN customers c ON c.id=r.customer_id
                WHERE r.customer_id=? ORDER BY r.id DESC
                """, customer.getId());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> pending() {
        return jdbc.queryForList("""
                SELECT r.id,r.customer_id AS customerId,c.business_name AS customerName,
                    c.service_package AS currentPackage,c.capacity_m3 AS currentCapacityM3,
                    r.requested_package AS requestedPackage,r.status,r.requested_at AS requestedAt,
                    r.effective_date AS effectiveDate,u.email AS requestedBy
                FROM customer_plan_change_requests r
                JOIN customers c ON c.id=r.customer_id JOIN users u ON u.id=r.requested_by
                WHERE r.status='PENDING' ORDER BY r.requested_at DESC,r.id DESC
                """);
    }

    @Transactional
    public Map<String, Object> decide(Long requestId, String decision, String adminEmail) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM customer_plan_change_requests WHERE id=? FOR UPDATE", requestId);
        if (rows.isEmpty()) throw new BusinessException(HttpStatus.NOT_FOUND, "PLAN_CHANGE_NOT_FOUND", "Không tìm thấy yêu cầu đổi gói");
        Map<String, Object> request = rows.getFirst();
        if (!"PENDING".equals(request.get("status"))) {
            throw new BusinessException(HttpStatus.CONFLICT, "PLAN_CHANGE_ALREADY_DECIDED", "Yêu cầu này đã được xử lý");
        }
        String normalized = decision == null ? "" : decision.trim().toUpperCase(java.util.Locale.ROOT);
        if (!List.of("APPROVE", "REJECT").contains(normalized)) {
            throw badRequest("decision chỉ nhận APPROVE hoặc REJECT");
        }
        LocalDate effectiveDate = null;
        String status = "REJECTED";
        if ("APPROVE".equals(normalized)) {
            Long customerId = ((Number) request.get("customer_id")).longValue();
            ServicePackage requestedPackage = ServicePackage.valueOf(String.valueOf(request.get("requested_package")));
            BigDecimalBox current = currentCapacity(customerId);
            if (requestedPackage.defaultCapacityM3().compareTo(current.capacity) <= 0) {
                throw badRequest("Yêu cầu không còn là gói nâng cấp so với gói hiện tại");
            }
            LocalDate today = LocalDate.now(BUSINESS_ZONE);
            List<Map<String, Object>> contracts = jdbc.queryForList("""
                    SELECT end_date FROM customer_contracts
                    WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=?
                    ORDER BY start_date DESC,id DESC LIMIT 1
                    """, customerId, today, today);
            if (contracts.isEmpty()) throw new BusinessException(HttpStatus.CONFLICT,
                    "ACTIVE_CONTRACT_REQUIRED", "Không còn hợp đồng đang có hiệu lực");
            effectiveDate = today.plusMonths(1).withDayOfMonth(1);
            if (effectiveDate.isAfter(asDate(contracts.getFirst().get("end_date")))) {
                throw new BusinessException(HttpStatus.CONFLICT, "UPGRADE_REQUIRES_RENEWAL",
                        "Hãy áp dụng gói mới khi gia hạn hợp đồng");
            }
            status = "APPROVED";
        }
        jdbc.update("""
                UPDATE customer_plan_change_requests SET status=?,effective_date=?,decided_by=(SELECT id FROM users WHERE LOWER(email)=LOWER(?)),decided_at=?
                WHERE id=?
                """, status, effectiveDate, adminEmail, LocalDateTime.now(BUSINESS_ZONE), requestId);
        return jdbc.queryForMap("""
                SELECT r.id,r.customer_id AS customerId,c.business_name AS customerName,
                    r.requested_package AS requestedPackage,r.status,r.requested_at AS requestedAt,
                    r.effective_date AS effectiveDate
                FROM customer_plan_change_requests r JOIN customers c ON c.id=r.customer_id WHERE r.id=?
                """, requestId);
    }

    @Scheduled(fixedDelay = 60000, initialDelay = 15000)
    @Transactional
    public void applyApprovedUpgrades() {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        List<Map<String, Object>> due = jdbc.queryForList("""
                SELECT * FROM customer_plan_change_requests
                WHERE status='APPROVED' AND effective_date<=? ORDER BY id FOR UPDATE
                """, today);
        for (Map<String, Object> row : due) {
            Long customerId = ((Number) row.get("customer_id")).longValue();
            jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE", Long.class, customerId);
            ServicePackage plan = ServicePackage.valueOf(String.valueOf(row.get("requested_package")));
            LocalDate effective = asDate(row.get("effective_date"));
            var activeContracts=jdbc.queryForList("SELECT id,start_date,end_date FROM customer_contracts WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=? FOR UPDATE",customerId,effective,effective);
            boolean available=true;
            for(var contract:activeContracts) {
                try { new ContractCapacityGuard(jdbc).ensureAvailable(plan.defaultCapacityM3(),effective,asDate(contract.get("end_date")),((Number)contract.get("id")).longValue()); }
                catch(BusinessException full) { if(!"WAREHOUSE_CAPACITY_EXCEEDED".equals(full.getCode())) throw full; available=false; break; }
            }
            if(!available) continue;
            int contracts = jdbc.update("""
                    UPDATE customer_contracts SET service_package=?,capacity_m3=?
                    WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=?
                    """, plan.name(), plan.defaultCapacityM3(), customerId, effective, effective);
            if (contracts == 0) continue;
            jdbc.update("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?",
                    plan.name(), plan.defaultCapacityM3(), customerId);
            jdbc.update("UPDATE customer_plan_change_requests SET status='APPLIED' WHERE id=?", row.get("id"));
        }
    }

    private BigDecimalBox currentCapacity(Long customerId) {
        java.math.BigDecimal capacity = jdbc.queryForObject(
                "SELECT capacity_m3 FROM customers WHERE id=?", java.math.BigDecimal.class, customerId);
        return new BigDecimalBox(capacity == null ? java.math.BigDecimal.ZERO : capacity);
    }

    private LocalDate asDate(Object value) {
        if (value instanceof LocalDate date) return date;
        if (value instanceof java.sql.Date date) return date.toLocalDate();
        return LocalDate.parse(value.toString());
    }

    private BusinessException badRequest(String message) {
        return new BusinessException(HttpStatus.BAD_REQUEST, "INVALID_PLAN_CHANGE", message);
    }

    private record BigDecimalBox(java.math.BigDecimal capacity) {}
}
