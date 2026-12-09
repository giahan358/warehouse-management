package com.warehouse.customer.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CustomerContractScheduler {
    private final JdbcTemplate jdbc;
    public CustomerContractScheduler(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Scheduled(fixedDelay = 60000, initialDelay = 10000)
    @Transactional
    public void activateRenewals() {
        new RentalBillingService(jdbc).expireHolds();
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh"));
        var due = jdbc.queryForList("""
                SELECT n.* FROM customer_contracts n JOIN customer_contracts old ON old.id=n.previous_contract_id
                WHERE n.start_date<=? AND n.end_date>=? AND n.status='ACTIVE' AND old.status='ACTIVE'
                ORDER BY n.id FOR UPDATE
                """, today, today);
        for (var contract : due) {
            Object customerId = contract.get("customer_id");
            jdbc.queryForObject("SELECT id FROM customers WHERE id=? FOR UPDATE", Long.class, customerId);
            BigDecimal capacity = (BigDecimal) contract.get("capacity_m3");
            BigDecimal occupied = jdbc.queryForObject("""
                    SELECT (SELECT COALESCE(SUM(i.quantity*p.volume_m3),0) FROM inventory i JOIN products p ON p.id=i.product_id WHERE i.customer_id=?)
                    + (SELECT COALESCE(SUM(ri.expected_quantity*p.volume_m3),0) FROM inbound_receipts r
                       JOIN inbound_receipt_items ri ON ri.receipt_id=r.id JOIN products p ON p.id=ri.product_id
                       WHERE r.customer_id=? AND r.status IN ('SCHEDULED','RECEIVING'))
                    """, BigDecimal.class, customerId, customerId);
            if (occupied.compareTo(capacity)>0) continue;
            jdbc.update("UPDATE customers SET service_package=?,capacity_m3=? WHERE id=?",
                    contract.get("service_package"), capacity, customerId);
            jdbc.update("UPDATE customer_contracts SET status='RENEWED' WHERE id=?", contract.get("previous_contract_id"));
        }
    }
}
