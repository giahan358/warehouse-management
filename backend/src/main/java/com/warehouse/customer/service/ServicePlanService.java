package com.warehouse.customer.service;

import com.warehouse.common.enums.ServicePackage;
import com.warehouse.common.exception.BusinessException;
import com.warehouse.customer.dto.ServicePlanResponse;
import com.warehouse.customer.dto.ServicePlanResponse.Fee;
import com.warehouse.customer.model.Customer;
import com.warehouse.customer.repository.CustomerRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ServicePlanService {
    private static final ZoneId BUSINESS_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private final JdbcTemplate jdbc;
    private final CustomerRepository customers;

    public ServicePlanService(JdbcTemplate jdbc, CustomerRepository customers) {
        this.jdbc = jdbc;
        this.customers = customers;
    }

    @Transactional(readOnly = true)
    public List<ServicePlanResponse> list() {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        return listOn(today);
    }

    private List<ServicePlanResponse> listOn(LocalDate today) {
        var tariffs = jdbc.queryForList("""
                SELECT id,name,service_type,service_package,unit,unit_price
                FROM service_tariffs
                WHERE status='ACTIVE' AND effective_from<=? AND (effective_to IS NULL OR effective_to>=?)
                ORDER BY effective_from DESC,id DESC
                """, today, today);
        return Arrays.stream(ServicePackage.values()).map(plan -> new ServicePlanResponse(
                plan, plan.defaultCapacityM3(), 12,
                "Thuê dung tích theo gói, trả trước từng kỳ; đã bao gồm xử lý nhập/xuất tiêu chuẩn. Chưa gồm VAT và vận chuyển.",
                new Fee(null, "Thuê kho theo gói", "tháng", RentalBillingService.monthlyFee(plan)), null, null))
                .toList();
    }

    @Transactional(readOnly = true)
    public ServicePlanResponse forBilling(Long customerId, LocalDate date) {
        var customer = customers.findById(customerId).orElseThrow(() ->
                new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_NOT_FOUND", "Không tìm thấy khách hàng"));
        var plan = BillingPackageResolver.resolve(jdbc, customerId, date, customer.getServicePackage());
        return listOn(date).stream().filter(row -> row.code() == plan).findFirst().orElseThrow();
    }

    private Fee fee(List<Map<String, Object>> tariffs, ServicePackage plan, String type) {
        // A package-specific rate takes precedence over a shared rate. Daily storage
        // rates must never be displayed or charged as monthly subscriptions.
        for (boolean shared : new boolean[] {false, true}) {
            for (var tariff : tariffs) {
                Object tariffPlan = tariff.get("service_package");
                if (!type.equals(tariff.get("service_type"))
                        || !(shared ? tariffPlan == null : plan.name().equals(tariffPlan))) continue;
                String unit = (String) tariff.get("unit");
                if ("STORAGE".equals(type) && !"tháng".equalsIgnoreCase(unit) && !"month".equalsIgnoreCase(unit)) continue;
                return new Fee(((Number) tariff.get("id")).longValue(), (String) tariff.get("name"),
                        unit, (BigDecimal) tariff.get("unit_price"));
            }
        }
        return null;
    }

    @Transactional(readOnly = true)
    public Subscription mine(String email) {
        var customer = customers.findCustomerDetailsByUserEmail(email).orElseThrow(() ->
                new BusinessException(HttpStatus.NOT_FOUND, "CUSTOMER_PROFILE_NOT_FOUND", "Chưa có hồ sơ khách hàng"));
        var plan = list().stream().filter(row -> row.code().name().equals(customer.getServicePackage())).findFirst().orElseThrow();
        var contracts = jdbc.queryForList("""
                SELECT start_date,end_date FROM customer_contracts
                WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=?
                ORDER BY start_date DESC,id DESC LIMIT 1
                """, customer.getId(), LocalDate.now(BUSINESS_ZONE), LocalDate.now(BUSINESS_ZONE));
        return new Subscription(plan, contracts.isEmpty() ? null : date(contracts.getFirst().get("start_date")),
                contracts.isEmpty() ? null : date(contracts.getFirst().get("end_date")));
    }

    @Transactional
    public void startContract(Customer customer) {
        new RentalBillingService(jdbc).start(customer);
    }

    @Transactional
    public void updateContract(Customer customer) {
        LocalDate today = LocalDate.now(BUSINESS_ZONE);
        var contracts = jdbc.queryForList("SELECT id,start_date,end_date FROM customer_contracts WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=? FOR UPDATE",customer.getId(),today,today);
        for (var contract : contracts) new ContractCapacityGuard(jdbc).ensureAvailable(customer.getCapacityM3(),
                date(contract.get("start_date")),date(contract.get("end_date")),((Number)contract.get("id")).longValue());
        jdbc.update("""
                UPDATE customer_contracts SET service_package=?,capacity_m3=?
                WHERE customer_id=? AND status='ACTIVE' AND start_date<=? AND end_date>=?
                """, customer.getServicePackage().name(), customer.getCapacityM3(), customer.getId(), today, today);
    }

    private LocalDate date(Object value) {
        return value instanceof java.sql.Date sqlDate ? sqlDate.toLocalDate() : LocalDate.parse(value.toString());
    }

    public record Subscription(ServicePlanResponse plan, LocalDate startDate, LocalDate endDate) {}
}
